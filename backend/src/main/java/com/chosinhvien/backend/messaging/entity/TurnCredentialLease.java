package com.chosinhvien.backend.messaging.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "turn_credential_leases") @Getter @NoArgsConstructor
public class TurnCredentialLease {
    @Id private UUID credentialId;
    @Column(nullable = false) private Instant expiresAt;
}
