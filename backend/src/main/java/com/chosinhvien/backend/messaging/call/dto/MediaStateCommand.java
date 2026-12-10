package com.chosinhvien.backend.messaging.call.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record MediaStateCommand(
        @NotNull UUID requestId,
        @NotNull UUID callId,
        boolean audioEnabled,
        boolean videoEnabled
) {
}
