package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.*;
import com.chosinhvien.backend.media.config.MediaRabbitConfiguration;
import com.chosinhvien.backend.media.dto.response.ObjectStat;
import com.chosinhvien.backend.media.entity.*;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.model.PublishedObject;
import com.chosinhvien.backend.media.repository.*;
import com.chosinhvien.backend.media.service.ChatUploadBridge;
import com.chosinhvien.backend.media.service.MediaOutboxDispatcher;
import com.chosinhvien.backend.media.service.UploadAuthorization;
import com.chosinhvien.backend.media.service.UploadConfirmStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Triển khai các cập nhật trạng thái ngắn trên PostgreSQL cho cả luồng Fast-Path (IMAGE/FILE)
 * và luồng bất đồng bộ (VIDEO -> media.video).
 */
@Service
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class UploadConfirmStoreImpl implements UploadConfirmStore {

    private final MediaUploadRepository uploadRepository;
    private final MediaAssetRepository assetRepository;
    private final MediaObjectRepository objectRepository;
    private final MediaJobRepository jobRepository;
    private final MediaOutboxRepository outboxRepository;
    private final ChatUploadBridge chatUploadBridge;
    private final UploadAuthorization authorization;
    private final ObjectProvider<MediaOutboxDispatcher> outboxDispatcherProvider;
    private final Clock clock;

    public UploadConfirmStoreImpl(
            MediaUploadRepository uploadRepository,
            MediaAssetRepository assetRepository,
            MediaObjectRepository objectRepository,
            MediaJobRepository jobRepository,
            MediaOutboxRepository outboxRepository,
            ChatUploadBridge chatUploadBridge,
            UploadAuthorization authorization,
            ObjectProvider<MediaOutboxDispatcher> outboxDispatcherProvider,
            @Qualifier("mediaClock") Clock clock) {
        this.uploadRepository = uploadRepository;
        this.assetRepository = assetRepository;
        this.objectRepository = objectRepository;
        this.jobRepository = jobRepository;
        this.outboxRepository = outboxRepository;
        this.chatUploadBridge = chatUploadBridge;
        this.authorization = authorization;
        this.outboxDispatcherProvider = outboxDispatcherProvider;
        this.clock = clock;
    }

    @Transactional(timeout = 10)
    @Override
    public MediaUpload saveMultipartId(UUID uploadId, String multipartId) {
        MediaUpload upload = uploadRepository.lock(uploadId).orElseThrow();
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
        MediaUpload upload = authorization.upload(ownerId, uploadId, true);

        if (upload.getStatus() == UploadStatus.PROCESSING || upload.getStatus() == UploadStatus.READY) {
            return upload;
        }
        validateConfirmPreconditions(ownerId, upload, stat);

        Instant now = clock.instant();
        upload.setConfirmedAt(now);
        upload.setSourceVersion(stat.version());
        upload.setStatus(UploadStatus.PROCESSING);

        if (upload.getMediaAssetId() != null) {
            assetRepository.findById(upload.getMediaAssetId()).ifPresent(asset -> {
                asset.setConfirmedAt(now);
                asset.setStatus(MediaStatus.PROCESSING);
            });
        }

        if (jobRepository.findByUploadId(upload.getId()).isEmpty()) {
            MediaJob job = jobRepository.saveAndFlush(
                    MediaJob.builder()
                            .uploadId(upload.getId())
                            .status(JobStatus.WAITING)
                            .attempts(0)
                            .nextAttemptAt(now)
                            .build());

            MediaOutbox outbox = outboxRepository.saveAndFlush(
                    MediaOutbox.builder()
                            .jobId(job.getId())
                            .routingKey(MediaRabbitConfiguration.VIDEO_QUEUE)
                            .nextAttemptAt(now)
                            .attempts(0)
                            .build());

            // Kích hoạt đẩy RabbitMQ ngay sau khi commit DB (loại bỏ độ trễ 1s của Outbox poll)
            UUID outboxId = outbox.getId();
            MediaOutboxDispatcher dispatcher = outboxDispatcherProvider.getIfAvailable();
            if (dispatcher != null && TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        dispatcher.dispatchAsync(outboxId);
                    }
                });
            }
        }

        return upload;
    }

    @Transactional(timeout = 10)
    @Override
    public MediaUpload commitSyncReady(
            UUID ownerId, UUID uploadId, ObjectStat stat, UUID attemptToken, List<PublishedObject> published) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, true);
        if (upload.getStatus() == UploadStatus.READY) {
            return upload;
        }
        validateConfirmPreconditions(ownerId, upload, stat);

        Instant now = clock.instant();
        MediaObject primaryObject = null;
        MediaObject thumbnailObject = null;

        for (PublishedObject pub : published) {
            MediaObject savedObj = objectRepository.save(
                    MediaObject.builder()
                            .uploadId(upload.getId())
                            .bucket(pub.bucket())
                            .objectKey(pub.key())
                            .role(pub.role())
                            .attemptToken(attemptToken)
                            .mimeType(pub.artifact().mimeType())
                            .fileSize(pub.artifact().fileSize())
                            .sha256(pub.artifact().sha256())
                            .width(pub.artifact().width())
                            .height(pub.artifact().height())
                            .durationMs(pub.artifact().durationMs())
                            .retained(true)
                            .deleteRequested(false)
                            .deleteAfter(now.plus(Duration.ofHours(24)))
                            .build());
            if (pub.role() == ObjectRole.ORIGINAL || (pub.role() == ObjectRole.DISPLAY && primaryObject == null)) {
                primaryObject = savedObj;
            }
            if (pub.role() == ObjectRole.THUMBNAIL) {
                thumbnailObject = savedObj;
            }
        }

        upload.setConfirmedAt(now);
        upload.setSourceVersion(stat.version());
        upload.setProcessedAt(now);
        upload.setStatus(UploadStatus.READY);
        upload.setErrorCode(null);

        if (upload.getPurpose() == UploadPurpose.LISTING && upload.getMediaAssetId() != null && primaryObject != null) {
            MediaObject finalPrimary = primaryObject;
            MediaObject finalThumb = thumbnailObject;
            assetRepository.findById(upload.getMediaAssetId()).ifPresent(asset -> {
                asset.setObjectKey(finalPrimary.getObjectKey());
                asset.setThumbnailObjectKey(finalThumb != null ? finalThumb.getObjectKey() : null);
                asset.setMimeType(finalPrimary.getMimeType());
                asset.setFileSize(finalPrimary.getFileSize());
                asset.setChecksum(finalPrimary.getSha256());
                asset.setWidth(finalPrimary.getWidth());
                asset.setHeight(finalPrimary.getHeight());
                asset.setDurationMs(finalPrimary.getDurationMs());
                asset.setConfirmedAt(now);
                asset.setProcessedAt(now);
                asset.setStatus(MediaStatus.READY);
                asset.setErrorMessage(null);
            });
        } else if (upload.getPurpose() == UploadPurpose.CHAT && primaryObject != null) {
            chatUploadBridge.ready(upload, primaryObject, thumbnailObject);
        }

        return upload;
    }

    @Transactional(timeout = 10)
    @Override
    public void markSyncRejected(UUID ownerId, UUID uploadId, String reason) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, true);
        if (upload.getStatus() != UploadStatus.PENDING_UPLOAD) {
            return;
        }
        Instant now = clock.instant();
        upload.setStatus(UploadStatus.REJECTED);
        upload.setProcessedAt(now);
        upload.setErrorCode(reason);

        if (upload.getMediaAssetId() != null) {
            assetRepository.findById(upload.getMediaAssetId()).ifPresent(asset -> {
                asset.setStatus(MediaStatus.REJECTED);
                asset.setErrorMessage(reason);
            });
        }
        chatUploadBridge.unavailable(upload, false);
    }

    private void validateConfirmPreconditions(UUID ownerId, MediaUpload upload, ObjectStat stat) {
        if (upload.getStatus() != UploadStatus.PENDING_UPLOAD) {
            String reason = upload.getStatus() == UploadStatus.EXPIRED ? "UPLOAD_EXPIRED" : "UPLOAD_CANCELLED";
            throw MediaException.conflict(reason);
        }

        UploadSession session = authorization.session(ownerId, upload.getSessionId(), false);
        Instant now = clock.instant();
        if (session.isClosed()) {
            throw MediaException.conflict("UPLOAD_CANCELLED");
        }
        if (!now.isBefore(session.getExpiresAt())) {
            throw MediaException.conflict("UPLOAD_EXPIRED");
        }

        if (stat == null || stat.size() <= 0) {
            throw MediaException.conflict("FILE_NOT_UPLOADED");
        }
        if (stat.size() != upload.getSourceSize()) {
            throw MediaException.rejected("SOURCE_CHANGED");
        }
    }
}
