package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.messaging.common.ReceiptType;
import com.chosinhvien.backend.messaging.config.ChatProperties;
import com.chosinhvien.backend.messaging.config.PeerProperties;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.request.CreateConversationRequest;
import com.chosinhvien.backend.messaging.dto.request.MarkReadRequest;
import com.chosinhvien.backend.messaging.dto.request.ReceiptCommand;
import com.chosinhvien.backend.messaging.dto.response.ChatCapabilitiesResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.dto.response.ConversationResponse;
import com.chosinhvien.backend.messaging.mapper.ChatMessageMapper;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import com.chosinhvien.backend.messaging.service.ChatService;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import com.chosinhvien.backend.messaging.service.ConversationService;
import com.chosinhvien.backend.messaging.service.MessagePersistenceService;
import com.chosinhvien.backend.messaging.service.MessageQueryService;
import com.chosinhvien.backend.messaging.service.ReceiptService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Điểm vào nghiệp vụ chat dùng chung cho REST và STOMP. Phân công cho các service
 * chuyên trách để controller không biết chi tiết writer cũ/mới hoặc cách đọc dữ liệu.
 */
@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements ChatService {
    private final MessagePersistenceService persistenceService;
    private final MessageQueryService queryService;
    private final ConversationService conversationService;
    private final ConversationAccessService accessService;
    private final ReceiptService receiptService;
    private final MessageRepository messageRepository;
    private final ChatMessageMapper messageMapper;
    private final ChatProperties properties;
    private final PeerProperties peerProperties;
    private final com.chosinhvien.backend.messaging.config.ChatAttachmentProperties attachmentProperties;

    @Override
    public ChatMessageResponse sendMessage(UserPrincipal principal, ChatMessageSendRequest request) {
        // Spring chọn đúng implementation writer theo durable-enabled khi khởi động.
        // Lớp facade không tự mở transaction để transaction ghi nằm trọn ở persistenceService.
        return persistenceService.send(principal, request);
    }

    @Override
    @Transactional(readOnly = true)
    public CursorPageResponse<ChatMessageResponse> getConversationMessages(
            UserPrincipal principal, UUID conversationId, Long cursor, int limit) {
        int pageSize = limit > 0 && limit <= 100 ? limit : 30;
        List<ChatMessageResponse> rows;
        // Sau cutover, lịch sử trả cả identity và receipt chuẩn từ read model mới.
        // Trước cutover vẫn đọc lịch sử cũ, nhưng không tự gán trạng thái đã nhận/đã lưu chắc chắn.
        if (properties.isDurableEnabled()) {
            rows = queryService.page(principal.getId(), conversationId,
                    cursor == null ? Long.MAX_VALUE : cursor, pageSize + 1, false);
        } else {
            accessService.requireMember(principal.getId(), conversationId, false);
            rows = messageRepository.findMessagesWithCursor(conversationId, cursor, PageRequest.of(0, pageSize + 1))
                    .stream().map(messageMapper::toLegacyResponse).toList();
        }
        // Cắt bỏ bản ghi lấy dư và dùng sequence của tin cũ nhất trong trang làm cursor tiếp.
        boolean hasNext = rows.size() > pageSize;
        List<ChatMessageResponse> page = hasNext ? rows.subList(0, pageSize) : rows;
        return CursorPageResponse.<ChatMessageResponse>builder().content(page).hasNext(hasNext)
                .nextCursor(page.isEmpty() ? null : String.valueOf(page.getLast().sequenceNumber()))
                .pageSize(pageSize).build();
    }

    @Override
    public ConversationResponse getOrCreateConversation(UserPrincipal principal, CreateConversationRequest request) {
        return conversationService.getOrCreate(principal, request);
    }

    @Override
    public List<ConversationResponse> getUserConversations(UserPrincipal principal) {
        return conversationService.list(principal);
    }

    @Override
    public void markAsRead(UserPrincipal principal, MarkReadRequest request) {
        receiptService.acknowledge(principal.getId(), new ReceiptCommand(request.messageId(), ReceiptType.READ));
    }

    @Override
    public ChatCapabilitiesResponse capabilities() {
        return new ChatCapabilitiesResponse(1, properties.isDurableEnabled(),
                properties.isDurableEnabled() && peerProperties.isEnabled(),
                properties.isDurableEnabled() && attachmentProperties.isEnabled());
    }
}
