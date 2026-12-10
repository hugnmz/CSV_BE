package com.chosinhvien.backend.messaging.call.dto;

import java.util.UUID;

public record AcceptedPayload(
        UUID callId,
        UUID conversationId,
        boolean directAllowed,
        String sdpAnswer
) {
}
