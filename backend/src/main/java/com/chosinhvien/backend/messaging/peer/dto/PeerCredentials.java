package com.chosinhvien.backend.messaging.peer.dto;

import java.util.List;
import java.util.UUID;

public record PeerCredentials(
        UUID linkId,
        long generation,
        long policyVersion,
        String iceTransportPolicy,
        long expiresAtEpochMillis,
        List<IceServer> iceServers
) {
}
