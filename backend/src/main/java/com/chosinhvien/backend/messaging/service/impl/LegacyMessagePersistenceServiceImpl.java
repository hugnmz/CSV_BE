package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.common.ChatMessageValidator;
import com.chosinhvien.backend.messaging.common.ChatRedisKeys;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.entity.Conversation;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import com.chosinhvien.backend.messaging.service.MessagePersistenceService;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import com.chosinhvien.backend.messaging.service.ChatNotificationSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.durable-enabled", havingValue = "false", matchIfMissing = true)
public class LegacyMessagePersistenceServiceImpl implements MessagePersistenceService {
    private final ConversationAccessService accessService;
    private final MessageRepository messageRepository;
    private final StringRedisTemplate redisTemplate;
    private final ChatNotificationSender notifications;

    @Override
    @Transactional(timeout = 10)
    public ChatMessageResponse send(UserPrincipal principal, ChatMessageSendRequest request) {
        if (request.attachmentId() != null) {
            throw new com.chosinhvien.backend.common.exception.BaseBusinessException(
                    com.chosinhvien.backend.common.exception.ErrorCode.CHAT_ATTACHMENT_UNAVAILABLE);
        }
        // Adapter chuyển tiếp chỉ hoạt động khi durable-enabled=false.
        // Khóa hội thoại để tuần tự hóa các lần cấp sequence trong phiên bản code này;
        // cơ chế Redis cũ vẫn chưa có bảo đảm lưu PostgreSQL/idempotency như writer mới.
        Conversation conversation = accessService.requireMember(principal.getId(), request.conversationId(), true);
        UUID partnerId = principal.getId().equals(conversation.getBuyer().getId())
                ? conversation.getSeller().getId() : conversation.getBuyer().getId();
        long sequence = nextLegacySequence(conversation.getId());
        ChatMessageResponse response = ChatMessageResponse.builder().id(UUID.randomUUID()).conversationId(conversation.getId())
                .senderId(principal.getId()).senderName(principal.getFullName())
                .content(ChatMessageValidator.normalize(request.content())).sequenceNumber(sequence)
                .createdAt(Instant.now()).clientMessageId(request.clientMessageId()).build();
        // Đưa vào stream trước khi phát echo. Nếu XADD lỗi thì không được báo đã tiếp nhận.
        // Echo vẫn chỉ là SERVER_ACCEPTED; worker sẽ lưu PostgreSQL ở bước riêng.
        redisTemplate.opsForStream().add(ChatRedisKeys.MESSAGE_STREAM, Map.of(
                "id", response.id().toString(), "convId", conversation.getId().toString(),
                "senderId", principal.getId().toString(), "content", response.content(),
                "seq", Long.toString(sequence), "createdAt", response.createdAt().toString(), "partnerId", partnerId.toString()));
        notifications.send(partnerId, "/queue/messages", response);
        notifications.send(principal.getId(), "/queue/messages", response);
        return response;
    }

    private long nextLegacySequence(UUID conversationId) {
        String key = ChatRedisKeys.SEQUENCE_PREFIX + conversationId;
        Long sequence = redisTemplate.opsForValue().increment(key);
        if (sequence == null) throw new IllegalStateException("Legacy sequence unavailable");
        // Khi Redis chưa có counter, nối tiếp sequence lớn nhất đã có trong PostgreSQL.
        // Đây là tương thích cơ chế cũ; chỉ writer PostgreSQL mới là đường chuẩn sau cutover.
        if (sequence == 1L) {
            long latest = messageRepository.findLatestMessage(conversationId).map(message -> message.getSequenceNumber()).orElse(0L);
            if (latest > 0) {
                sequence = latest + 1;
                redisTemplate.opsForValue().set(key, Long.toString(sequence));
            }
        }
        return sequence;
    }
}
