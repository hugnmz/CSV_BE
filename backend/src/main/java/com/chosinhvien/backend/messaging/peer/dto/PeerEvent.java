package com.chosinhvien.backend.messaging.peer.dto;

import java.util.UUID;

public record PeerEvent(
        String type,
        UUID requestId,
        Object payload,
        String errorCode,
        boolean retryable
) {

    public static PeerEvent success(String type, UUID requestId, Object payload) {
        return new PeerEvent(type, requestId, payload, null, false);
    }

    public static PeerEvent error(String code, boolean retryable) {
        return new PeerEvent("ERROR", null, null, code, retryable);
    }

    public static PeerEvent error(UUID requestId, String code, boolean retryable) {
        return new PeerEvent("ERROR", requestId, null, code, retryable);
    }
}
