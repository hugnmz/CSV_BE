package com.chosinhvien.backend.messaging.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "turn_revocation_outbox") @Getter @NoArgsConstructor
public class TurnRevocationEvent {
    @Id private UUID credentialId;
    @Column(nullable = false) private Instant denyUntil;
    @Column(nullable = false) private int attempts;
    @Column(nullable = false) private Instant nextAttemptAt;
}
