package com.chosinhvien.backend.messaging.service.model;

import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import java.util.UUID;

public record ConversationParticipants(
        UUID buyerId,
        UUID sellerId,
        long expiresAtNanos
) {

    public boolean includes(UUID accountId) {
        return buyerId.equals(accountId) || sellerId.equals(accountId);
    }

    public UUID partnerOf(UUID accountId) {
        if (buyerId.equals(accountId)) {
            return sellerId;
        }
        if (sellerId.equals(accountId)) {
            return buyerId;
        }
        throw new ChatCommandException(ChatErrorCode.FORBIDDEN);
    }
}
