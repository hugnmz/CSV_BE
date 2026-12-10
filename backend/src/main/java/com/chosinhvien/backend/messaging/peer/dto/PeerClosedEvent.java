package com.chosinhvien.backend.messaging.peer.dto;

import java.util.UUID;

public record PeerClosedEvent(
        UUID linkId,
        long generation
) {
}
