package com.chosinhvien.backend.messaging.repository.projection;

import java.time.Instant;
import java.util.UUID;

/**
 * Dữ liệu đọc phẳng từ một query nối message, người gửi và receipt.
 * Đây là projection nội bộ, chưa phải DTO trả cho client.
 */
public record ChatMessageProjection(
        UUID id, UUID conversationId, UUID senderId, String senderName, String content,
        Long sequenceNumber, Instant createdAt, String clientMessageId, String kind,
        Instant receivedAt, Instant readAt, Long readSequence, Instant watermarkAt, UUID attachmentId) {
    public ChatMessageProjection(UUID id, UUID conversationId, UUID senderId, String senderName, String content,
            Long sequenceNumber, Instant createdAt, String clientMessageId, String kind,
            Instant receivedAt, Instant readAt, Long readSequence, Instant watermarkAt) {
        this(id, conversationId, senderId, senderName, content, sequenceNumber, createdAt, clientMessageId, kind,
                receivedAt, readAt, readSequence, watermarkAt, null);
    }
}
