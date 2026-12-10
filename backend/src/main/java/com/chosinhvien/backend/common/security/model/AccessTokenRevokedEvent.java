package com.chosinhvien.backend.common.security.model;

import java.util.UUID;

public record AccessTokenRevokedEvent(
        String fingerprint,
        UUID sessionId
) {
}
