package com.chosinhvien.backend.media.entity;

import com.chosinhvien.backend.common.entity.BaseEntity;
import com.chosinhvien.backend.media.common.*;

import jakarta.persistence.*;

import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.UUID;

/**
 * Ledger object được ghi TRƯỚC PUT. Giữ deletion intent cho cả trường hợp PUT xong nhưng
 * response/commit bị mất.
 */
@Entity
@Table(name = "media_objects")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class MediaObject extends BaseEntity {
    @Column(nullable = false)
    private UUID uploadId;

    @Column(nullable = false, length = 120)
    private String bucket;

    @Column(nullable = false, length = 500)
    private String objectKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ObjectRole role;

    private UUID attemptToken;

    @Column(length = 100)
    private String mimeType;

    private Long fileSize;

    @Column(length = 64)
    private String sha256;

    private Integer width;
    private Integer height;
    private Long durationMs;

    @Column(nullable = false)
    private boolean retained;

    @Column(nullable = false)
    private boolean deleteRequested;

    @Column(nullable = false)
    private Instant deleteAfter;

    private Instant deletedAt;
    @Version private Long version;
}
