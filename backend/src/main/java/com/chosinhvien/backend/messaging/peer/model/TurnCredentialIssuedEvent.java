package com.chosinhvien.backend.messaging.peer.model;

import java.time.Instant;
import java.util.UUID;

public record TurnCredentialIssuedEvent(UUID credential, Instant expiry) {
}
