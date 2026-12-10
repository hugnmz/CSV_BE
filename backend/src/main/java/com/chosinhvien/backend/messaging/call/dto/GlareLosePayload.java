package com.chosinhvien.backend.messaging.call.dto;

import java.util.UUID;

public record GlareLosePayload(
        UUID losingCallId,
        UUID winningCallId,
        UUID conversationId
) {
}
