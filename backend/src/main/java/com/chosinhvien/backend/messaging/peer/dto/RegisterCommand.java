package com.chosinhvien.backend.messaging.peer.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record RegisterCommand(
        @NotNull UUID requestId,
        @NotNull UUID ownerGroupId
) {
}
