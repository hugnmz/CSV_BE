package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.service.MediaChatBindingService;
import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.common.ChatMessageValidator;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.entity.ChatCounter;
import com.chosinhvien.backend.messaging.entity.Conversation;
import com.chosinhvien.backend.messaging.entity.Message;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import com.chosinhvien.backend.messaging.repository.ChatCounterRepository;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import com.chosinhvien.backend.messaging.service.ChatEventService;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import com.chosinhvien.backend.messaging.service.MessagePersistenceService;
import com.chosinhvien.backend.messaging.service.MessageQueryService;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writer PostgreSQL của phase 2. Message, sequence, thời gian hội thoại và event outbox
 * được xử lý trong cùng transaction; retry không tạo message mới.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.durable-enabled", havingValue = "true")
public class MessagePersistenceServiceImpl implements MessagePersistenceService {
    private final MessageRepository messageRepository;
    private final ChatCounterRepository counterRepository;
    private final UserRepository userRepository;
    private final ConversationAccessService accessService;
    private final MessageQueryService queryService;
    private final ChatEventService eventService;
    private final ChatAttachmentStateService attachments;
    private final ObjectProvider<MediaChatBindingService> mediaChatBindingProvider;

    @Override
    @Transactional(timeout = 10)
    public ChatMessageResponse send(UserPrincipal principal, ChatMessageSendRequest request) {

        // Bước 1: Chuẩn hóa nội dung và kiểm tra UUID trước khi truy cập dữ liệu.
        // Người gửi luôn lấy từ phiên xác thực; không tin senderId do client tự khai báo.
        String content = ChatMessageValidator.normalize(request.content());
        UUID clientId = ChatMessageValidator.clientId(request.clientMessageId());
        UUID senderId = principal.getId();

        // Bước 2: Kiểm tra thành viên và khóa hàng hội thoại đến hết transaction.
        // Các lần gửi/retry cùng hội thoại phải đi qua vùng khóa này để không cùng cấp sequence
        // hoặc cùng kết luận rằng một clientMessageId chưa tồn tại.
        Conversation conversation = accessService.requireMember(senderId, request.conversationId(), true);
        UUID partnerId = senderId.equals(conversation.getBuyer().getId())
                ? conversation.getSeller().getId() : conversation.getBuyer().getId();
        // Bước 3: Tìm theo bộ khóa hội thoại + người gửi + UUID phía client.
        // Retry hợp lệ trả lại bản tin đã lưu; tái sử dụng UUID cho nội dung khác là lỗi conflict.
        Optional<Message> existing = messageRepository.findByConversationIdAndSenderIdAndClientMessageId(
                request.conversationId(), senderId, clientId);
        if (existing.isPresent()) {
            if (!content.equals(existing.get().getContent())
                    || !java.util.Objects.equals(request.attachmentId(), existing.get().getAttachmentId())) {
                throw new ChatCommandException(ChatErrorCode.IDEMPOTENCY_CONFLICT, request.clientMessageId());
            }
            ChatMessageResponse canonical = queryService.byId(existing.get().getId());
            // Gửi lại xác nhận cho người gửi trong trường hợp response của lần trước bị mất.
            // Không tạo message hoặc cấp thêm sequence cho lần retry này.
            eventService.enqueue(senderId, "/queue/messages", canonical);
            return canonical;
        }
        UUID mediaUploadId = null;
        MediaChatBindingService mediaChatBinding =
                mediaChatBindingProvider != null ? mediaChatBindingProvider.getIfAvailable() : null;
        if (request.attachmentId() != null) {
            // Nếu pipeline media mới đang bật, khóa SESSION -> UPLOAD trước khi khóa ChatAttachment
            if (mediaChatBinding != null) {
                mediaUploadId = mediaChatBinding.prepare(senderId, conversation.getId(), request.attachmentId());
            }
            var attachment = attachments.forMessage(senderId, conversation.getId(), request.attachmentId());
            if (!attachment.getFilename().equals(content)) {
                throw new ChatCommandException(ChatErrorCode.INVALID_CONTENT, request.clientMessageId());
            }
        }
        // Bước 4: Cấp sequence bằng counter PostgreSQL trong cùng transaction.
        // Nếu các bước sau thất bại, cả thay đổi counter lẫn message sẽ rollback cùng nhau.
        ChatCounter counter = counterRepository.findById(conversation.getId())
                .orElseGet(() -> ChatCounter.builder().conversationId(conversation.getId())
                        .lastSequence(messageRepository.findMaxSequence(conversation.getId())).build());
        if (counter.getLastSequence() >= ChatMessageValidator.MAX_SAFE_SEQUENCE) {
            throw new ChatCommandException(ChatErrorCode.SEQUENCE_EXHAUSTED, request.clientMessageId());
        }
        long sequence = counter.getLastSequence() + 1;
        counter.setLastSequence(sequence);
        // Khởi tạo từ lịch sử một lần; không tự reset sequence khi đổi writer.
        // Khóa hội thoại ở bước 2 bao phủ cả trường hợp chưa có hàng counter để khóa.
        counterRepository.save(counter);

        Message message = Message.builder().conversation(conversation).sender(userRepository.getReferenceById(senderId))
                .content(content).sequenceNumber(sequence).clientMessageId(clientId)
                .attachmentId(request.attachmentId()).kind(request.attachmentId() == null ? "TEXT" : "FILE").build();
        conversation.setUpdatedAt(Instant.now());

        // Bước 5: Flush để câu truy vấn đọc canonical bên dưới nhìn thấy bản ghi JPA vừa tạo.
        // Flush chưa phải commit; Spring chỉ commit khi method kết thúc thành công.
        Message saved = messageRepository.saveAndFlush(message);
        if (mediaChatBinding != null && mediaUploadId != null) {
            // Gắn cố định messageId vào MediaUpload để chặn hủy sau khi tin nhắn đã lưu
            mediaChatBinding.attach(mediaUploadId, saved.getId());
        }
        ChatMessageResponse canonical = queryService.byId(saved.getId());

        // Bước 6: Ghi hai sự kiện outbox trong transaction hiện tại, chưa phát STOMP ở đây.
        // Worker chỉ đọc được sự kiện sau commit; lỗi ghi outbox sẽ làm transaction rollback.
        eventService.enqueue(senderId, "/queue/messages", canonical);
        eventService.enqueue(partnerId, "/queue/messages", canonical);
        return canonical;
    }
}
