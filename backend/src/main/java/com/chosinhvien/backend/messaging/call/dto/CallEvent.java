package com.chosinhvien.backend.messaging.call.dto;

import java.util.UUID;

public record CallEvent(
        String type,
        UUID requestId,
        UUID callId,
        Object payload,
        String errorCode,
        boolean retryable
) {

    public static CallEvent success(String type, UUID requestId, UUID callId, Object payload) {
        return new CallEvent(type, requestId, callId, payload, null, false);
    }

    public static CallEvent error(UUID requestId, UUID callId, String errorCode, boolean retryable) {
        return new CallEvent("ERROR", requestId, callId, null, errorCode, retryable);
    }
}
