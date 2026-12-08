package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.common.exception.ErrorCode;
import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.common.VirusScanVerdict;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.*;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * Triển khai orchestrator xử lý MediaJob trên worker, áp dụng Open/Closed Principle:
 * ủy quyền sinh thành phẩm qua danh sách chiến lược List<MediaRenditionProcessor> thay vì hard-code từng loại.
 */
@Service
@Slf4j
@ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
public class MediaJobProcessorImpl implements MediaJobProcessor {

    private final MediaJobLeaseService leaseService;
    private final MediaSnapshotService snapshotService;
    private final MediaMimeDetector mimeDetector;
    private final MediaFilePolicy filePolicy;
    private final MediaVirusScanner virusScanner;
    private final List<MediaRenditionProcessor> renditionProcessors;
    private final UploadObjectStorage storage;
    private final MediaUploadProperties properties;
    private final ScheduledExecutorService timers;

    public MediaJobProcessorImpl(
            MediaJobLeaseService leaseService,
            MediaSnapshotService snapshotService,
            MediaMimeDetector mimeDetector,
            MediaFilePolicy filePolicy,
            MediaVirusScanner virusScanner,
            List<MediaRenditionProcessor> renditionProcessors,
            UploadObjectStorage storage,
            MediaUploadProperties properties,
            @Qualifier("mediaTimers") ScheduledExecutorService timers) {
        this.leaseService = leaseService;
        this.snapshotService = snapshotService;
        this.mimeDetector = mimeDetector;
        this.filePolicy = filePolicy;
        this.virusScanner = virusScanner;
        this.renditionProcessors = renditionProcessors;
        this.storage = storage;
        this.properties = properties;
        this.timers = timers;
    }

    @Override
    public void process(UUID jobId) {
        Optional<MediaJobLeaseService.ClaimedJob> claimedOpt = leaseService.claim(jobId);
        if (claimedOpt.isEmpty()) {
            return;
        }

        MediaJobLeaseService.ClaimedJob claimed = claimedOpt.get();
        MediaUpload upload = claimed.upload();
        UUID leaseToken = claimed.leaseToken();
        AtomicBoolean leaseAlive = new AtomicBoolean(true);

        // Bật tác vụ nền gia hạn lease mỗi 15 giây trên pool riêng để video dài không bị mất lease
        ScheduledFuture<?> heartbeat = timers.scheduleAtFixedRate(() -> {
            try {
                if (!leaseService.renewLease(jobId, leaseToken)) {
                    leaseAlive.set(false);
                }
            } catch (Exception ex) {
                log.warn("Lỗi gia hạn lease cho jobId={}", jobId, ex);
            }
        }, 15, 15, TimeUnit.SECONDS);

        Path workDir = null;
        try {
            Files.createDirectories(properties.getTemporaryDirectory());
            workDir = Files.createTempDirectory(properties.getTemporaryDirectory(), "media-job-");

            // Bước 1: Tải bản chụp bất biến và xác minh kích thước + SHA-256
            Path snapshot = snapshotService.downloadVerified(upload, workDir);
            ensureLeaseAlive(leaseAlive);

            // Bước 2: Phát hiện MIME thực bằng Tika, kiểm tra chính sách và quét cấu trúc archive
            String detectedMime = mimeDetector.detect(snapshot, upload.getFilename());
            filePolicy.actual(upload.getDeclaredType(), detectedMime, upload.getSourceSize());
            mimeDetector.inspectArchiveIfNeeded(snapshot, detectedMime);
            ensureLeaseAlive(leaseAlive);

            // Bước 3: Quét mã độc bằng ClamAV trên chính snapshot vừa kiểm tra
            VirusScanVerdict verdict = virusScanner.scan(snapshot);
            if (verdict == VirusScanVerdict.INFECTED) {
                leaseService.failPermanent(jobId, leaseToken, "CONTENT_REJECTED", true);
                return;
            }
            ensureLeaseAlive(leaseAlive);

            // Bước 4: Sinh thành phẩm qua danh sách MediaRenditionProcessor (mở rộng không cần sửa class này)
            List<RenderedArtifact> artifacts = buildArtifacts(upload, snapshot, detectedMime, workDir);
            ensureLeaseAlive(leaseAlive);

            // Bước 5: Ghi sổ cái MediaObject TRƯỚC khi PUT từng thành phẩm lên MinIO
            List<MediaJobLeaseService.PublishedObject> published = publishArtifacts(upload, leaseToken, artifacts);
            ensureLeaseAlive(leaseAlive);

            // Bước 6: Commit READY nguyên tử
            leaseService.commitReady(jobId, leaseToken, published);
        } catch (MediaException ex) {
            boolean policyError = ex.getErrorCode() == ErrorCode.MEDIA_REJECTED
                    || ex.getErrorCode() == ErrorCode.MEDIA_INVALID;
            String reason = ex.getReason() != null ? ex.getReason() : "CONTENT_REJECTED";
            if (policyError) {
                leaseService.failPermanent(jobId, leaseToken, reason, true);
            } else {
                leaseService.scheduleRetry(jobId, leaseToken, reason);
            }
        } catch (LeaseLostException ex) {
            log.info("Dừng xử lý jobId={} vì lease đã mất hoặc upload đã bị hủy", jobId);
        } catch (Exception ex) {
            log.warn("Lỗi kỹ thuật khi xử lý jobId={}, sẽ lên lịch retry", jobId, ex);
            leaseService.scheduleRetry(jobId, leaseToken, "PROCESSING_FAILED");
        } finally {
            heartbeat.cancel(false);
            deleteQuietly(workDir);
        }
    }

    private List<RenderedArtifact> buildArtifacts(
            MediaUpload upload, Path snapshot, String detectedMime, Path workDir)
            throws IOException, InterruptedException {
        List<RenderedArtifact> results = new ArrayList<>();

        // Chat và File tổng quát luôn giữ nguyên bản gốc đã kiểm dịch (ORIGINAL) để bảo toàn SHA-256
        if (upload.getPurpose() == UploadPurpose.CHAT || upload.getKind() == UploadKind.FILE) {
            results.add(new RenderedArtifact(
                    ObjectRole.ORIGINAL,
                    snapshot,
                    detectedMime,
                    upload.getSourceSize(),
                    upload.getSourceSha256(),
                    null,
                    null,
                    null));
        }

        // Gọi các bộ rendition processor phù hợp với loại media (OCP: tự động nhận processor mới qua Spring DI)
        for (MediaRenditionProcessor processor : renditionProcessors) {
            if (processor.supports(upload.getKind())) {
                results.addAll(processor.process(snapshot, workDir));
            }
        }

        return results;
    }

    private List<MediaJobLeaseService.PublishedObject> publishArtifacts(
            MediaUpload upload, UUID attemptToken, List<RenderedArtifact> artifacts) {
        List<MediaJobLeaseService.PublishedObject> published = new ArrayList<>(artifacts.size());

        for (RenderedArtifact artifact : artifacts) {
            boolean isPublicListingMedia = upload.getPurpose() == UploadPurpose.LISTING
                    && upload.getKind() != UploadKind.FILE
                    && artifact.role() != ObjectRole.ORIGINAL;

            String bucket = isPublicListingMedia
                    ? properties.getPublicBucket()
                    : properties.getPrivateBucket();
            String key = buildArtifactKey(upload, attemptToken, artifact.role());

            UUID objectId = leaseService.registerCandidate(
                    upload.getId(), bucket, key, artifact.role(), attemptToken, artifact);
            storage.write(bucket, key, artifact.file(), artifact.mimeType(), isPublicListingMedia);
            published.add(new MediaJobLeaseService.PublishedObject(objectId, artifact.role(), bucket, key, artifact));
        }
        return published;
    }

    private String buildArtifactKey(MediaUpload upload, UUID attemptToken, ObjectRole role) {
        String prefix = upload.getPurpose() == UploadPurpose.CHAT ? "available" : "listings";
        return prefix + "/" + upload.getId() + "/" + attemptToken + "/" + role.name().toLowerCase();
    }

    private void ensureLeaseAlive(AtomicBoolean leaseAlive) {
        if (!leaseAlive.get()) {
            throw new LeaseLostException();
        }
    }

    private void deleteQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private static final class LeaseLostException extends RuntimeException {}
}
