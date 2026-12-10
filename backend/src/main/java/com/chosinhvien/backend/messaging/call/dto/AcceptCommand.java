package com.chosinhvien.backend.messaging.call.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record AcceptCommand(
        @NotNull UUID requestId,
        @NotNull UUID callId,
        boolean relayOnly,
        @NotNull @Size(max = 65536) String sdpAnswer
) {
}
