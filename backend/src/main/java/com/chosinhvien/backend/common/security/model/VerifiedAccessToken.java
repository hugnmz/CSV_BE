package com.chosinhvien.backend.common.security.model;

import java.time.Instant;
import java.util.UUID;

public record VerifiedAccessToken(
        UUID userId,
        Instant expiresAt,
        String fingerprint,
        UUID sessionId
) {

    public VerifiedAccessToken(UUID userId, Instant expiresAt) {
        this(userId, expiresAt, null, null);
    }
}
