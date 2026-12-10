package com.chosinhvien.backend.messaging.call.dto;

import com.chosinhvien.backend.messaging.enums.CallMediaMode;
import java.util.UUID;

public record IncomingCallPayload(
        UUID callId,
        UUID conversationId,
        UUID callerId,
        String callerName,
        CallMediaMode mediaMode,
        boolean directAllowed,
        String sdpOffer,
        CallCredentials credentials
) {
}
