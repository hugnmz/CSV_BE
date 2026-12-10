package com.chosinhvien.backend.messaging.peer.dto;

import java.util.UUID;

public record OwnerView(
        UUID sessionId,
        long ownerGeneration,
        long leaseMillis,
        long heartbeatMillis,
        int maxPeerLinks,
        boolean directEnabled
) {
}
