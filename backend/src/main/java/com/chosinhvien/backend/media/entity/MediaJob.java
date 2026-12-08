package com.chosinhvien.backend.media.entity;

import com.chosinhvien.backend.common.entity.BaseEntity;
import com.chosinhvien.backend.media.common.*;

import jakarta.persistence.*;

import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.UUID;

/**
 * Nguồn sự thật về retry/lease. RabbitMQ có thể mất kết nối hoặc giao trùng mà không mất ý định xử
 * lý.
 */
@Entity
@Table(name = "media_jobs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class MediaJob extends BaseEntity {
    @Column(nullable = false, unique = true)
    private UUID uploadId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private JobStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(nullable = false)
    private Instant nextAttemptAt;

    private UUID leaseToken;
    private Instant leaseUntil;
    private Instant dispatchedAt;

    @Column(length = 100)
    private String errorCode;

    @Version private Long version;
}