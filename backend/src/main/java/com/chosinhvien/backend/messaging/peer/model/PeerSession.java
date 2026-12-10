package com.chosinhvien.backend.messaging.peer.model;

import java.util.UUID;

public record PeerSession(
        UUID id,
        UUID accountId,
        UUID groupId,
        String stompId,
        long generation
) {
}
