package com.chosinhvien.backend.messaging.peer.model;

import java.time.Instant;
import java.util.UUID;

public record TurnRevocationCommand(UUID credential, Instant until, int attempts) {
}
