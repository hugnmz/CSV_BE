package com.chosinhvien.backend.messaging.repository.projection;

import java.time.Instant;
import java.util.UUID;

public record ChatMessageProjection(
        UUID id,
        UUID conversationId,
        UUID senderId,
        String senderName,
        String content,
        Long sequenceNumber,
        Instant createdAt,
        String clientMessageId,
        String kind,
        String metadata,
        UUID attachmentId
) {
}
