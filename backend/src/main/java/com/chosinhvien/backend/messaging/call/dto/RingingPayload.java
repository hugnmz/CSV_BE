package com.chosinhvien.backend.messaging.call.dto;

import java.util.UUID;

public record RingingPayload(
        UUID callId,
        UUID conversationId,
        boolean directAllowed
) {
}
