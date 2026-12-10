package com.chosinhvien.backend.messaging.peer.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;

public record CreateLinkCommand(
        @NotNull UUID sessionId,
        @Positive long ownerGeneration,
        @NotNull UUID conversationId
) {
}
