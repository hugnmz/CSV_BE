package com.chosinhvien.backend.messaging.call.dto;

import com.chosinhvien.backend.messaging.peer.dto.Ice;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record IceCommand(
        @NotNull UUID requestId,
        @NotNull UUID callId,
        @NotNull @Valid Ice ice
) {
}
