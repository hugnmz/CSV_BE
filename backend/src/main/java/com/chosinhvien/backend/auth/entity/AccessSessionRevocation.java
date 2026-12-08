package com.chosinhvien.backend.auth.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "access_session_revocations") @Getter @NoArgsConstructor
public class AccessSessionRevocation {
    @Id private UUID sessionId;
    @Column(nullable = false) private Instant expiresAt;
}
