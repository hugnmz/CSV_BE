package com.chosinhvien.backend.messaging.call.dto;

import java.time.Instant;
import java.util.UUID;

public record CallSummaryPayload(
        UUID callId,
        UUID conversationId,
        UUID callerId,
        String callerName,
        String content,
        String metadata,
        Instant createdAt
) {
}
