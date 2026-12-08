package com.chosinhvien.backend.media.entity;

import com.chosinhvien.backend.common.entity.BaseEntity;

import jakarta.persistence.*;

import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.UUID;

/**
 * Ý định phát message được commit cùng job. Chỉ sentAt sau publisher confirm và không bị return.
 */
@Entity
@Table(name = "media_outbox")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class MediaOutbox extends BaseEntity {
    @Column(nullable = false)
    private UUID jobId;

    @Column(nullable = false, length = 80)
    private String routingKey;

    @Column(nullable = false)
    private Instant nextAttemptAt;

    private UUID leaseToken;
    private Instant leaseUntil;
    private Instant sentAt;

    @Column(nullable = false)
    private int attempts;

    @Version private Long version;
}