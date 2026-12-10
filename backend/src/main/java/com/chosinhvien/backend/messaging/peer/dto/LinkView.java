package com.chosinhvien.backend.messaging.peer.dto;

import java.util.UUID;

public record LinkView(
        UUID id,
        UUID conversationId,
        UUID selfSessionId,
        UUID remoteSessionId,
        UUID remoteAccountId,
        long generation,
        long policyVersion,
        long revision,
        boolean initiator,
        boolean directAllowed,
        boolean ownConsent,
        boolean peerConsent
) {
}
