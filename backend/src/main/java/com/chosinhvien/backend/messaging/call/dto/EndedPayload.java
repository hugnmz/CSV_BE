package com.chosinhvien.backend.messaging.call.dto;

import com.chosinhvien.backend.messaging.enums.CallEndReason;
import java.util.UUID;

public record EndedPayload(
        UUID callId,
        UUID conversationId,
        CallEndReason reason,
        long durationSeconds,
        CallSummaryPayload summary
) {
}
