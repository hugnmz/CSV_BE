package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.media.common.*;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.request.InitMediaUploadRequest;
import com.chosinhvien.backend.media.entity.MediaAsset;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.MediaAssetRepository;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.service.ChatUploadBridge;
import com.chosinhvien.backend.media.service.MediaFilePolicy;
import com.chosinhvien.backend.media.service.UploadAuthorization;
import com.chosinhvien.backend.media.service.UploadInitStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Transaction ngắn duy nhất đảm bảo nguyên tử cho: kiểm tra quota, idempotency,
 * đặt chỗ MediaAsset/ChatAttachment và ghi sổ cái MediaObject (SOURCE).
 * Tuyệt đối không gọi MinIO hoặc RabbitMQ trong lớp này.
 */
@Service
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class UploadInitStoreImpl implements UploadInitStore {

    // Ngưỡng chuyển từ POST Policy đơn sang S3 Multipart Upload (10 MiB theo mục 5.2 đặc tả)
    private static final long SINGLE_POST_THRESHOLD_BYTES = 10L * 1024 * 1024;
    private static final Duration QUARANTINE_RETENTION = Duration.ofHours(24);

    private final UserRepository userRepository;
    private final MediaUploadRepository uploadRepository;
    private final MediaAssetRepository assetRepository;
    private final MediaObjectRepository objectRepository;
    private final UploadAuthorization authorization;
    private final MediaFilePolicy filePolicy;
    private final ChatUploadBridge chatUploadBridge;
    private final MediaUploadProperties properties;
    private final Clock clock;

    public UploadInitStoreImpl(
            UserRepository userRepository,
            MediaUploadRepository uploadRepository,
            MediaAssetRepository assetRepository,
            MediaObjectRepository objectRepository,
            UploadAuthorization authorization,
            MediaFilePolicy filePolicy,
            ChatUploadBridge chatUploadBridge,
            MediaUploadProperties properties,
            @Qualifier("mediaClock") Clock clock) {
        this.userRepository = userRepository;
        this.uploadRepository = uploadRepository;
        this.assetRepository = assetRepository;
        this.objectRepository = objectRepository;
        this.authorization = authorization;
        this.filePolicy = filePolicy;
        this.chatUploadBridge = chatUploadBridge;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(timeout = 10)
    @Override
    public MediaUpload initialize(UUID ownerId, InitMediaUploadRequest request) {
        // Bước 1: Kiểm tra chính sách tên tệp, MIME khai báo và giới hạn dung lượng theo loại thực
        String safeFilename = filePolicy.filename(request.filename());
        UploadKind kind = filePolicy.kind(request.mimeType());
        filePolicy.validate(request.mimeType(), request.fileSize());

        // Bước 2: Khóa dòng user để giữ chỗ quota nguyên tử giữa các request init đồng thời
        userRepository.lockForChatQuota(ownerId);

        // Bước 3: Kiểm tra lũy đẳng theo (ownerId, requestId) - retry mạng không tạo media mới hay trừ quota 2 lần
        Optional<MediaUpload> existingOpt = uploadRepository.findByOwnerIdAndRequestId(ownerId, request.requestId());
        if (existingOpt.isPresent()) {
            MediaUpload existing = existingOpt.get();
            if (!isSameInitRequest(existing, request, safeFilename)) {
                throw MediaException.conflict("IDEMPOTENCY_CONFLICT");
            }
            return existing;
        }

        // Bước 4: Khóa và xác thực phiên upload còn hiệu lực (chưa đóng và chưa hết hạn heartbeat)
        UploadSession session = authorization.session(ownerId, request.sessionId(), true);
        Instant now = clock.instant();
        if (session.isClosed()) {
            throw MediaException.conflict("UPLOAD_CANCELLED");
        }
        if (!now.isBefore(session.getExpiresAt())) {
            throw MediaException.conflict("UPLOAD_EXPIRED");
        }

        // Bước 5: Kiểm tra hạn mức tần suất (init/phút), số upload đồng thời và quota 24 giờ
        enforceQuotas(ownerId, request.fileSize(), now);

        // Bước 6: Khởi tạo bản ghi MediaUpload với sourceKey sinh từ UUID (không dùng tên gốc từ client)
        TransferMode mode = request.fileSize() > SINGLE_POST_THRESHOLD_BYTES
                ? TransferMode.MULTIPART
                : TransferMode.POST;
        String sourceKey = "quarantine/" + session.getId() + "/" + UUID.randomUUID();

        MediaUpload upload = MediaUpload.builder()
                .sessionId(session.getId())
                .ownerId(ownerId)
                .requestId(request.requestId())
                .purpose(session.getPurpose())
                .kind(kind)
                .status(UploadStatus.PENDING_UPLOAD)
                .mode(mode)
                .filename(safeFilename)
                .declaredType(request.mimeType())
                .sourceSize(request.fileSize())
                .sourceSha256(request.sourceSha256())
                .sourceBucket(properties.getQuarantineBucket())
                .sourceKey(sourceKey)
                .credentialExpiresAt(now.plus(properties.getCredentialTtl()))
                .build();

        // Lưu trước để Hibernate tự sinh UUID (tránh lỗi detached entity)
        MediaUpload saved = uploadRepository.saveAndFlush(upload);

        // Bước 7: Đặt chỗ entity tương ứng theo mục đích (LISTING -> MediaAsset, CHAT -> ChatAttachment)
        if (session.getPurpose() == UploadPurpose.LISTING) {
            MediaAsset asset = assetRepository.save(
                    MediaAsset.builder()
                            .uploadedBy(userRepository.getReferenceById(ownerId))
                            .mediaType(mapAssetType(kind))
                            .objectKey(sourceKey)
                            .originalName(safeFilename)
                            .mimeType(request.mimeType())
                            .fileSize(request.fileSize())
                            .checksum(request.sourceSha256())
                            .status(MediaStatus.PENDING_UPLOAD)
                            .expiresAt(session.getExpiresAt())
                            .build());
            saved.setMediaAssetId(asset.getId());
        } else {
            chatUploadBridge.reserve(saved, session, request);
        }

        // Bước 8: Ghi trước sổ cái MediaObject (SOURCE) để đảm bảo không bỏ sót object nếu client PUT muộn
        objectRepository.save(
                MediaObject.builder()
                        .uploadId(saved.getId())
                        .bucket(saved.getSourceBucket())
                        .objectKey(saved.getSourceKey())
                        .role(ObjectRole.SOURCE)
                        .mimeType(saved.getDeclaredType())
                        .fileSize(saved.getSourceSize())
                        .sha256(saved.getSourceSha256())
                        .retained(true)
                        .deleteRequested(false)
                        .deleteAfter(now.plus(QUARANTINE_RETENTION))
                        .build());

        return saved;
    }

    private void enforceQuotas(UUID ownerId, long requestedBytes, Instant now) {
        long perMinute = uploadRepository.countByOwnerIdAndCreatedAtGreaterThanEqual(
                ownerId, now.minus(Duration.ofMinutes(1)));
        if (perMinute >= properties.getPerMinute()) {
            throw MediaException.conflict("UPLOAD_QUOTA_EXCEEDED");
        }

        long active = uploadRepository.active(ownerId);
        if (active >= properties.getActiveUploads()) {
            throw MediaException.conflict("UPLOAD_QUOTA_EXCEEDED");
        }

        long dailyUsed = uploadRepository.reserved(ownerId, now.minus(Duration.ofHours(24)));
        if (dailyUsed + requestedBytes > properties.getDailyBytes()) {
            throw MediaException.conflict("UPLOAD_QUOTA_EXCEEDED");
        }
    }

    private boolean isSameInitRequest(MediaUpload existing, InitMediaUploadRequest request, String safeFilename) {
        return existing.getSessionId().equals(request.sessionId())
                && existing.getFilename().equals(safeFilename)
                && existing.getDeclaredType().equals(request.mimeType())
                && existing.getSourceSize() == request.fileSize()
                && existing.getSourceSha256().equals(request.sourceSha256())
                && Objects.equals(existing.getChatAttachmentId(), request.chatAttachmentId());
    }

    private MediaAssetType mapAssetType(UploadKind kind) {
        return switch (kind) {
            case IMAGE -> MediaAssetType.IMAGE;
            case VIDEO -> MediaAssetType.VIDEO;
            case FILE -> MediaAssetType.FILE;
        };
    }
}
