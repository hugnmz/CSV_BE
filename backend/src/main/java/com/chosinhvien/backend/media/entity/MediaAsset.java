package com.chosinhvien.backend.media.entity;

import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.common.entity.BaseEntity;
import com.chosinhvien.backend.media.common.MediaAssetType;
import com.chosinhvien.backend.media.common.MediaStatus;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.Instant;

@Entity
@Table(name = "media_assets")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class MediaAsset extends BaseEntity {

    // Người upload - quan hệ với User
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "uploaded_by", nullable = false)
    private User uploadedBy;

    // IMAGE | VIDEO
    @Enumerated(EnumType.STRING)
    @Column(name = "media_type", nullable = false, length = 20)
    private MediaAssetType mediaType;

    // MinIO / S3 Object Key
    @Column(name = "object_key", nullable = false, unique = true, length = 500)
    private String objectKey;

    // Key thumbnail (dành cho video hoặc bản preview của ảnh)
    @Column(name = "thumbnail_object_key", length = 500)
    private String thumbnailObjectKey;

    // Metadata gốc
    @Column(name = "original_name", nullable = false, length = 255)
    private String originalName;

    @Column(name = "mime_type", length = 100)
    private String mimeType;

    @Column(name = "file_size")
    private Long fileSize;

    // Checksum (SHA-256) phục vụ kiểm tra toàn vẹn hoặc phát hiện duplicate
    @Column(name = "checksum", length = 64)
    private String checksum;

    // Kích thước hiển thị
    private Integer width;
    private Integer height;

    // Thời lượng (ms) cho video
    @Column(name = "duration_ms")
    private Long durationMs;

    // Vòng đời file
    @Enumerated(EnumType.STRING)
    @Builder.Default
    @Column(name = "status", nullable = false, length = 30)
    private MediaStatus status = MediaStatus.PENDING_UPLOAD;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    // Upload session timeout
    @Column(name = "expires_at")
    private Instant expiresAt;

    // Thời điểm Backend xác nhận object đã upload thành công
    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    // Thời điểm hoàn tất thumbnail/metadata processing
    @Column(name = "processed_at")
    private Instant processedAt;
}
