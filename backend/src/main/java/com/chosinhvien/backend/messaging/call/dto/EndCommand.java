package com.chosinhvien.backend.messaging.call.dto;

import com.chosinhvien.backend.messaging.enums.CallEndReason;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record EndCommand(
        @NotNull UUID requestId,
        @NotNull UUID callId,
        @NotNull CallEndReason reason
) {
}
