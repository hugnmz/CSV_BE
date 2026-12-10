package com.chosinhvien.backend.messaging.peer.model;

import java.time.Instant;

public record CachedTurnCredential(Instant expiresAt, String username, String password) {
}
