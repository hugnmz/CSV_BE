package com.chosinhvien.backend.messaging.call.dto;

import java.util.UUID;

public record MediaStatePayload(
        UUID callId,
        UUID senderId,
        boolean audioEnabled,
        boolean videoEnabled
) {
}
