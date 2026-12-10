package com.chosinhvien.backend.messaging.call.dto;

import com.chosinhvien.backend.messaging.peer.dto.IceServer;
import java.util.List;

public record CallCredentials(
        String iceTransportPolicy,
        long expiresAtEpochMillis,
        List<IceServer> iceServers
) {
}
