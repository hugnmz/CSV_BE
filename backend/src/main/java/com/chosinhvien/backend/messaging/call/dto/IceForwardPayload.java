package com.chosinhvien.backend.messaging.call.dto;

import com.chosinhvien.backend.messaging.peer.dto.Ice;
import java.util.UUID;

public record IceForwardPayload(
        UUID callId,
        Ice ice
) {
}
