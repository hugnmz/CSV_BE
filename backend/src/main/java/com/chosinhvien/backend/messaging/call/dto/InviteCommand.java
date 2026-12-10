package com.chosinhvien.backend.messaging.call.dto;

import com.chosinhvien.backend.messaging.enums.CallMediaMode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record InviteCommand(
        @NotNull UUID requestId,
        @NotNull UUID callId,
        @NotNull UUID conversationId,
        @NotNull CallMediaMode mediaMode,
        boolean relayOnly,
        @NotNull @Size(max = 65536) String sdpOffer
) {
}
