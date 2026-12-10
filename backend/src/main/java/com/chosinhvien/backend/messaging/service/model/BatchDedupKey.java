package com.chosinhvien.backend.messaging.service.model;

import java.util.UUID;

public record BatchDedupKey(
        UUID conversationId,
        UUID senderId,
        UUID clientMessageId
) {
}
