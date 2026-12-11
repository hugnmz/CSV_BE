package com.chosinhvien.backend.media.entity;

import com.chosinhvien.backend.common.entity.BaseEntity;
import com.chosinhvien.backend.media.common.*;

import jakarta.persistence.*;

import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.UUID;

/** Nguồn upload và binding. ID do Hibernate sinh khi persist; không tự gán ID detached. */
@Entity
@Table(name = "media_uploads")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class MediaUpload extends BaseEntity {
    @Column(nullable = false)
    private UUID sessionId;

    @Column(nullable = false)
    private UUID ownerId;

    @Column(nullable = false)
    private UUID requestId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UploadPurpose purpose;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UploadKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UploadStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransferMode mode;

    @Column(nullable = false, length = 255)
    private String filename;

    @Column(nullable = false, length = 100)
    private String declaredType;

    @Column(nullable = false)
    private long sourceSize;

    @Column(nullable = false, length = 64)
    private String sourceSha256;

    @Column(nullable = false, length = 120)
    private String sourceBucket;

    @Column(nullable = false, length = 500)
    private String sourceKey;

    @Column(length = 200)
    private String sourceVersion;

    @Column(length = 500)
    private String multipartId;

    private Instant credentialExpiresAt;
    private Instant confirmedAt;
    private Instant processedAt;
    private UUID mediaAssetId;
    private UUID chatAttachmentId;
    // Binding là quyền sử dụng, độc lập với trạng thái bytes đã kiểm dịch READY.
    private UUID listingId;
    private UUID messageId;
    private UUID avatarUserId;

    @Column(length = 100)
    private String errorCode;

    @Version private Long version;
}

