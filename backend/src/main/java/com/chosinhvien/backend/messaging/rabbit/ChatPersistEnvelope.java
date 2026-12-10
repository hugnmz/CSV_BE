package com.chosinhvien.backend.messaging.rabbit;

import java.time.Instant;
import java.util.UUID;

public record ChatPersistEnvelope(
        UUID id,
        UUID conversationId,
        UUID senderId,
        String senderName,
        String content,
        UUID clientMessageId,
        UUID attachmentId,
        String kind,
        String metadata,
        Instant createdAt
) {
}
