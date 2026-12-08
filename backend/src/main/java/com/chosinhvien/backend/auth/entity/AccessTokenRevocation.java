package com.chosinhvien.backend.auth.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "access_token_revocations") @Getter @NoArgsConstructor
public class AccessTokenRevocation {
    @Id @Column(length = 64) private String fingerprint;
    @Column(nullable = false) private Instant expiresAt;
}
