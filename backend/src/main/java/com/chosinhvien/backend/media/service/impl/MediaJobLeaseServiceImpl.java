package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.*;
import com.chosinhvien.backend.media.config.MediaRabbitConfiguration;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.MediaStatusEvent;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.entity.MediaJob;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaOutbox;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.model.ClaimedJob;
import com.chosinhvien.backend.media.model.PublishedObject;
import com.chosinhvien.backend.media.repository.*;
import com.chosinhvien.backend.media.service.ChatUploadBridge;
import com.chosinhvien.backend.media.service.MediaJobLeaseService;
import com.chosinhvien.backend.media.service.MediaStatusNotifier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Quản lý transaction ngắn cho vòng đời MediaJob (VIDEO):
 * - Dùng batch lock MediaObject (không N+1).
 * - Đẩy STOMP /user/queue/media-status sau khi commit READY / REJECTED / FAILED.
 */
@Service
@ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
public class MediaJobLeaseServiceImpl implements MediaJobLeaseService {

    private static final int MAX_ATTEMPTS = 4;
    private static final long[] RETRY_DELAY_SECONDS = {30L, 120L, 600L};

    private final MediaJobRepository jobRepository;
    private final MediaUploadRepository uploadRepository;
    private final MediaObjectRepository objectRepository;
    private final MediaAssetRepository assetRepository;
    private final MediaOutboxRepository outboxRepository;
    private final ChatUploadBridge chatUploadBridge;
    private final MediaStatusNotifier statusNotifier;
    private final MediaUploadProperties properties;
    private final Clock clock;

    public MediaJobLeaseServiceImpl(
            MediaJobRepository jobRepository,
            MediaUploadRepository uploadRepository,
            MediaObjectRepository objectRepository,
            MediaAssetRepository assetRepository,
            MediaOutboxRepository outboxRepository,
            ChatUploadBridge chatUploadBridge,
            MediaStatusNotifier statusNotifier,
            MediaUploadProperties properties,
            @Qualifier("mediaClock") Clock clock) {
        this.jobRepository = jobRepository;
        this.uploadRepository = uploadRepository;
        this.objectRepository = objectRepository;
        this.assetRepository = assetRepository;
        this.outboxRepository = outboxRepository;
        this.chatUploadBridge = chatUploadBridge;
        this.statusNotifier = statusNotifier;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(timeout = 10)
    @Override
    public Optional<ClaimedJob> claim(UUID jobId) {
        MediaJob job = jobRepository.lock(jobId).orElse(null);
        if (job == null) {
            return Optional.empty();
        }
        Instant now = clock.instant();

        if (job.getStatus() == JobStatus.DONE || job.getStatus() == JobStatus.CANCELLED || job.getStatus() == JobStatus.FAILED) {
            return Optional.empty();
        }
        if (job.getStatus() == JobStatus.RUNNING && job.getLeaseUntil() != null && now.isBefore(job.getLeaseUntil())) {
            return Optional.empty();
        }

        MediaUpload upload = uploadRepository.lock(job.getUploadId()).orElse(null);
        if (upload == null || upload.getStatus() != UploadStatus.PROCESSING) {
            job.setStatus(JobStatus.CANCELLED);
            job.setLeaseToken(null);
            job.setLeaseUntil(null);
            return Optional.empty();
        }

        UUID leaseToken = UUID.randomUUID();
        job.setStatus(JobStatus.RUNNING);
        job.setLeaseToken(leaseToken);
        job.setLeaseUntil(now.plus(properties.getLeaseTtl()));
        job.setAttempts(job.getAttempts() + 1);
        return Optional.of(new ClaimedJob(job.getId(), leaseToken, upload));
    }

    @Transactional(timeout = 10)
    @Override
    public boolean renewLease(UUID jobId, UUID leaseToken) {
        MediaJob job = jobRepository.lock(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.RUNNING || !leaseToken.equals(job.getLeaseToken())) {
            return false;
        }
        MediaUpload upload = uploadRepository.findById(job.getUploadId()).orElse(null);
        if (upload == null || upload.getStatus() != UploadStatus.PROCESSING) {
            job.setStatus(JobStatus.CANCELLED);
            job.setLeaseToken(null);
            job.setLeaseUntil(null);
            return false;
        }
        job.setLeaseUntil(clock.instant().plus(properties.getLeaseTtl()));
        return true;
    }

    @Transactional(timeout = 10)
    @Override
    public UUID registerCandidate(
            UUID uploadId, String bucket, String key, ObjectRole role, UUID attemptToken, RenderedArtifact artifact) {
        Instant now = clock.instant();
        MediaObject saved = objectRepository.save(
                MediaObject.builder()
                        .uploadId(uploadId)
                        .bucket(bucket)
                        .objectKey(key)
                        .role(role)
                        .attemptToken(attemptToken)
                        .mimeType(artifact.mimeType())
                        .fileSize(artifact.fileSize())
                        .sha256(artifact.sha256())
                        .width(artifact.width())
                        .height(artifact.height())
                        .durationMs(artifact.durationMs())
                        .retained(false)
                        .deleteRequested(true)
                        .deleteAfter(now.plus(Duration.ofHours(24)))
                        .build());
        return saved.getId();
    }

    @Transactional(timeout = 10)
    @Override
    public boolean commitReady(UUID jobId, UUID leaseToken, List<PublishedObject> published) {
        MediaJob job = jobRepository.lock(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.RUNNING || !leaseToken.equals(job.getLeaseToken())) {
            return false;
        }
        MediaUpload upload = uploadRepository.lock(job.getUploadId()).orElse(null);
        if (upload == null || upload.getStatus() != UploadStatus.PROCESSING) {
            job.setStatus(JobStatus.CANCELLED);
            job.setLeaseToken(null);
            job.setLeaseUntil(null);
            return false;
        }

        Instant now = clock.instant();
        List<UUID> pubIds = published.stream().map(PublishedObject::objectId).toList();
        Map<UUID, MediaObject> lockedObjects = objectRepository.lockAllByIdInOrderById(pubIds).stream()
                .collect(Collectors.toMap(MediaObject::getId, Function.identity()));

        MediaObject primaryObject = null;
        MediaObject thumbnailObject = null;
        for (PublishedObject pub : published) {
            MediaObject obj = lockedObjects.get(pub.objectId());
            if (obj == null) {
                throw new IllegalStateException("Thiếu MediaObject candidate id=" + pub.objectId());
            }
            obj.setRetained(true);
            obj.setDeleteRequested(false);
            if (pub.role() == ObjectRole.DISPLAY && primaryObject == null) {
                primaryObject = obj;
            }
            if (pub.role() == ObjectRole.THUMBNAIL) {
                thumbnailObject = obj;
            }
        }

        upload.setStatus(UploadStatus.READY);
        upload.setProcessedAt(now);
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
                asset.setProcessedAt(now);
                asset.setStatus(MediaStatus.READY);
                asset.setErrorMessage(null);
            });
        } else if (upload.getPurpose() == UploadPurpose.CHAT && primaryObject != null) {
            chatUploadBridge.ready(upload, primaryObject, thumbnailObject);
        }

        job.setStatus(JobStatus.DONE);
        job.setLeaseToken(null);
        job.setLeaseUntil(null);
        job.setErrorCode(null);

        statusNotifier.notifyAfterCommit(
                upload.getOwnerId(),
                new MediaStatusEvent(
                        upload.getId(),
                        UploadStatus.READY,
                        upload.getMediaAssetId(),
                        upload.getChatAttachmentId(),
                        null));
        return true;
    }

    @Transactional(timeout = 10)
    @Override
    public void scheduleRetry(UUID jobId, UUID leaseToken, String errorCode) {
        MediaJob job = jobRepository.lock(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.RUNNING || !leaseToken.equals(job.getLeaseToken())) {
            return;
        }
        if (job.getAttempts() >= MAX_ATTEMPTS) {
            failPermanentLocked(job, errorCode, false);
            return;
        }

        int delayIndex = Math.min(job.getAttempts() - 1, RETRY_DELAY_SECONDS.length - 1);
        Instant nextAttempt = clock.instant().plusSeconds(RETRY_DELAY_SECONDS[Math.max(0, delayIndex)]);

        job.setStatus(JobStatus.WAITING);
        job.setLeaseToken(null);
        job.setLeaseUntil(null);
        job.setDispatchedAt(null);
        job.setNextAttemptAt(nextAttempt);
        job.setErrorCode(errorCode);

        outboxRepository.save(
                MediaOutbox.builder()
                        .jobId(job.getId())
                        .routingKey(MediaRabbitConfiguration.VIDEO_QUEUE)
                        .nextAttemptAt(nextAttempt)
                        .attempts(0)
                        .build());
    }

    @Transactional(timeout = 10)
    @Override
    public void failPermanent(UUID jobId, UUID leaseToken, String errorCode, boolean policyRejected) {
        MediaJob job = jobRepository.lock(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.RUNNING || !leaseToken.equals(job.getLeaseToken())) {
            return;
        }
        failPermanentLocked(job, errorCode, policyRejected);
    }

    private void failPermanentLocked(MediaJob job, String errorCode, boolean policyRejected) {
        Instant now = clock.instant();
        MediaUpload upload = uploadRepository.lock(job.getUploadId()).orElse(null);
        if (upload != null && upload.getStatus() == UploadStatus.PROCESSING) {
            UploadStatus finalStatus = policyRejected ? UploadStatus.REJECTED : UploadStatus.FAILED;
            upload.setStatus(finalStatus);
            upload.setProcessedAt(now);
            upload.setErrorCode(errorCode);

            if (upload.getMediaAssetId() != null) {
                assetRepository.findById(upload.getMediaAssetId()).ifPresent(asset -> {
                    asset.setStatus(policyRejected ? MediaStatus.REJECTED : MediaStatus.FAILED);
                    asset.setErrorMessage(errorCode);
                });
            }
            chatUploadBridge.unavailable(upload, false);

            objectRepository.markDeleteRequestedByUploadIds(List.of(upload.getId()), now);

            statusNotifier.notifyAfterCommit(
                    upload.getOwnerId(),
                    new MediaStatusEvent(
                            upload.getId(),
                            finalStatus,
                            upload.getMediaAssetId(),
                            upload.getChatAttachmentId(),
                            errorCode));
        }

        job.setStatus(JobStatus.FAILED);
        job.setLeaseToken(null);
        job.setLeaseUntil(null);
        job.setErrorCode(errorCode);
    }
}
