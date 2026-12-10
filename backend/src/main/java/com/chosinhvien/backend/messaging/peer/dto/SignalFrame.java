package com.chosinhvien.backend.messaging.peer.dto;

import com.chosinhvien.backend.messaging.enums.PeerSignalKind;
import java.util.UUID;

public record SignalFrame(
        LinkView link,
        UUID negotiationId,
        PeerSignalKind kind,
        String sdp,
        Ice ice
) {
}
