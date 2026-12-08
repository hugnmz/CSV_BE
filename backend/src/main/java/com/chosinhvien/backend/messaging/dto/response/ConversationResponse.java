package com.chosinhvien.backend.messaging.dto.response;

import java.time.Instant;
import java.util.UUID;
import lombok.Builder;

@Builder
public record ConversationResponse(
        UUID id,
        UUID partnerId,
        String partnerName,
        String lastMessage,
        Instant lastMessageAt,
        Instant updatedAt,
        Long unreadCount,
        Long readSequence
) {
}
