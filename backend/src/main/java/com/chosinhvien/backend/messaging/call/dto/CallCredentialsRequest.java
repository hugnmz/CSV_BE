package com.chosinhvien.backend.messaging.call.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CallCredentialsRequest(
        @NotNull UUID conversationId,
        boolean relayOnly
) {
}
