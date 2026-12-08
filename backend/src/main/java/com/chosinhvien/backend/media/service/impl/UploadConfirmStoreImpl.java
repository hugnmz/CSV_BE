package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.JobStatus;
import com.chosinhvien.backend.media.common.MediaStatus;
import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.config.MediaRabbitConfiguration;
import com.chosinhvien.backend.media.dto.response.ObjectStat;
import com.chosinhvien.backend.media.entity.MediaJob;
import com.chosinhvien.backend.media.entity.MediaOutbox;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.MediaAssetRepository;
import com.chosinhvien.backend.media.repository.MediaJobRepository;
import com.chosinhvien.backend.media.repository.MediaOutboxRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.service.UploadAuthorization;
import com.chosinhvien.backend.media.service.UploadConfirmStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Triển khai các cập nhật trạng thái ngắn trên PostgreSQL cho luồng upload & confirm.
 */
@Service
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class UploadConfirmStoreImpl implements UploadConfirmStore {

    private final MediaUploadRepository uploadRepository;
    private final MediaAssetRepository assetRepository;
    private final MediaJobRepository jobRepository;
    private final MediaOutboxRepository outboxRepository;
    private final UploadAuthorization authorization;
    private final Clock clock;

    public UploadConfirmStoreImpl(
            MediaUploadRepository uploadRepository,
            MediaAssetRepository assetRepository,
            MediaJobRepository jobRepository,
            MediaOutboxRepository outboxRepository,
            UploadAuthorization authorization,
            @Qualifier("mediaClock") Clock clock) {
        this.uploadRepository = uploadRepository;
        this.assetRepository = assetRepository;
        this.jobRepository = jobRepository;
        this.outboxRepository = outboxRepository;
        this.authorization = authorization;
        this.clock = clock;
    }

    @Transactional(timeout = 10)
    @Override
    public MediaUpload saveMultipartId(UUID uploadId, String multipartId) {
        MediaUpload upload = uploadRepository.lock(uploadId).orElseThrow();
        // Chỉ gán nếu vẫn đang PENDING_UPLOAD và chưa có multipartId (chống ghi đè khi gọi song song)
        if (upload.getStatus() == UploadStatus.PENDING_UPLOAD && upload.getMultipartId() == null) {
            upload.setMultipartId(multipartId);
        }
        return upload;
    }

    @Transactional(timeout = 10)
    @Override
    public MediaUpload updateCredentialExpiry(UUID ownerId, UUID uploadId, Instant expiresAt) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, true);
        if (upload.getStatus() != UploadStatus.PENDING_UPLOAD) {
            throw MediaException.conflict("UPLOAD_NOT_PENDING");
        }
        upload.setCredentialExpiresAt(expiresAt);
        return upload;
    }

    @Transactional(timeout = 10)
    @Override
    public MediaUpload confirm(UUID ownerId, UUID uploadId, ObjectStat stat) {
        // Khóa theo đúng thứ tự SESSION -> UPLOAD để tránh deadlock với cancel/bind
        MediaUpload upload = authorization.upload(ownerId, uploadId, true);

        // Lũy đẳng: gọi confirm lặp lại khi đã PROCESSING hoặc READY thì trả trạng thái hiện có, không tạo thêm job
        if (upload.getStatus() == UploadStatus.PROCESSING || upload.getStatus() == UploadStatus.READY) {
            return upload;
        }

        // Chặn confirm nếu media đã bị hủy, hết hạn hoặc đang trong tiến trình xóa
        if (upload.getStatus() != UploadStatus.PENDING_UPLOAD) {
            String reason = upload.getStatus() == UploadStatus.EXPIRED ? "UPLOAD_EXPIRED" : "UPLOAD_CANCELLED";
            throw MediaException.conflict(reason);
        }

        // Kiểm tra phiên soạn thảo còn hợp lệ trước khi nhận file vào pipeline xử lý
        UploadSession session = authorization.session(ownerId, upload.getSessionId(), false);
        Instant now = clock.instant();
        if (session.isClosed()) {
            throw MediaException.conflict("UPLOAD_CANCELLED");
        }
        if (!now.isBefore(session.getExpiresAt())) {
            throw MediaException.conflict("UPLOAD_EXPIRED");
        }

        // Xác minh kết quả statObject từ MinIO: phải tồn tại và khớp tuyệt đối dung lượng đã khai báo
        if (stat == null || stat.size() <= 0) {
            throw MediaException.conflict("FILE_NOT_UPLOADED");
        }
        if (stat.size() != upload.getSourceSize()) {
            throw MediaException.rejected("SOURCE_CHANGED");
        }

        // Chuyển trạng thái sang PROCESSING và ghi lại versionId nguồn bất biến
        upload.setConfirmedAt(now);
        upload.setSourceVersion(stat.version());
        upload.setStatus(UploadStatus.PROCESSING);

        // Đồng bộ trạng thái MediaAsset nếu là ảnh/video/file của bài đăng
        if (upload.getMediaAssetId() != null) {
            assetRepository.findById(upload.getMediaAssetId()).ifPresent(asset -> {
                asset.setConfirmedAt(now);
                asset.setStatus(MediaStatus.PROCESSING);
            });
        }

        // Tạo đúng 1 MediaJob + 1 MediaOutbox trong cùng transaction (chặn tạo trùng nếu đã có job)
        if (jobRepository.findByUploadId(upload.getId()).isEmpty()) {
            MediaJob job = jobRepository.saveAndFlush(
                    MediaJob.builder()
                            .uploadId(upload.getId())
                            .status(JobStatus.WAITING)
                            .attempts(0)
                            .nextAttemptAt(now)
                            .build());

            // Định tuyến video sang queue riêng để không làm nghẽn ảnh và file chat
            String routingKey = upload.getKind() == UploadKind.VIDEO
                    ? MediaRabbitConfiguration.VIDEO_QUEUE
                    : MediaRabbitConfiguration.LIGHT_QUEUE;

            outboxRepository.save(
                    MediaOutbox.builder()
                            .jobId(job.getId())
                            .routingKey(routingKey)
                            .nextAttemptAt(now)
                            .attempts(0)
                            .build());
        }

        return upload;
    }
}
