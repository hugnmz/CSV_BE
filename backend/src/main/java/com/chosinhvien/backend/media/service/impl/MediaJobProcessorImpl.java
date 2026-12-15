package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.common.exception.ErrorCode;
import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.exception.LeaseLostException;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.model.ClaimedJob;
import com.chosinhvien.backend.media.model.PublishedObject;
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
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * Orchestrator xử lý bất đồng bộ chuyên biệt cho VIDEO trên queue media.video:
 * - Không qua ClamAV / Tika (ffprobe + ffmpeg tự xác thực & đóng gói lại MP4 +faststart sạch).
 * - Không lưu thừa bản ORIGINAL cho video Chat (chỉ giữ display.mp4 + thumbnail.webp kèm tag status=temp).
 */
@Service
@Slf4j
@ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
public class MediaJobProcessorImpl implements MediaJobProcessor {

    private final MediaJobLeaseService leaseService;
    private final MediaSnapshotService snapshotService;
    private final List<MediaRenditionProcessor> renditionProcessors;
    private final UploadObjectStorage storage;
    private final MediaUploadProperties properties;
    private final ScheduledExecutorService timers;
    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public MediaJobProcessorImpl(
            MediaJobLeaseService leaseService,
            MediaSnapshotService snapshotService,
            List<MediaRenditionProcessor> renditionProcessors,
            UploadObjectStorage storage,
            MediaUploadProperties properties,
            @Qualifier("mediaTimers") ScheduledExecutorService timers) {
        this.leaseService = leaseService;
        this.snapshotService = snapshotService;
        this.renditionProcessors = renditionProcessors;
        this.storage = storage;
        this.properties = properties;
        this.timers = timers;
    }

    @Override
    public void process(UUID jobId) {
        Optional<ClaimedJob> claimedOpt = leaseService.claim(jobId);
        if (claimedOpt.isEmpty()) {
            return;
        }

        ClaimedJob claimed = claimedOpt.get();
        MediaUpload upload = claimed.upload();
        UUID leaseToken = claimed.leaseToken();
        AtomicBoolean leaseAlive = new AtomicBoolean(true);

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
            workDir = Files.createTempDirectory(properties.getTemporaryDirectory(), "media-vid-");

            // Bước 1: Tải video nguồn vào tmpfs và kiểm tra kích thước
            Path snapshot = snapshotService.downloadVerified(upload, workDir);
            ensureLeaseAlive(leaseAlive);

            // Bước 2: Chạy FFprobe + Smart Faststart Remux / Transcode + thumbnail.webp
            List<RenderedArtifact> artifacts = buildArtifacts(upload, snapshot, workDir);
            ensureLeaseAlive(leaseAlive);

            // Bước 3: Đăng ký candidate & PUT song song display.mp4 + thumbnail.webp kèm tag status=temp
            List<PublishedObject> published = publishArtifacts(upload, leaseToken, artifacts);
            ensureLeaseAlive(leaseAlive);

            // Bước 4: Commit READY + đẩy STOMP /user/queue/media-status
            leaseService.commitReady(jobId, leaseToken, published);
        } catch (CompletionException ex) {
            if (ex.getCause() instanceof MediaException me) {
                handleMediaException(jobId, leaseToken, me);
            } else {
                leaseService.scheduleRetry(jobId, leaseToken, "PROCESSING_FAILED");
            }
        } catch (MediaException ex) {
            handleMediaException(jobId, leaseToken, ex);
        } catch (LeaseLostException ex) {
            log.info("Dừng xử lý jobId={} vì lease đã mất hoặc upload đã bị hủy", jobId);
        } catch (Exception ex) {
            log.warn("Lỗi kỹ thuật khi xử lý video jobId={}, sẽ lên lịch retry", jobId, ex);
            leaseService.scheduleRetry(jobId, leaseToken, "PROCESSING_FAILED");
        } finally {
            heartbeat.cancel(false);
            deleteQuietly(workDir);
        }
    }

    private void handleMediaException(UUID jobId, UUID leaseToken, MediaException ex) {
        boolean policyError = ex.getErrorCode() == ErrorCode.MEDIA_REJECTED
                || ex.getErrorCode() == ErrorCode.MEDIA_INVALID;
        String reason = ex.getReason() != null ? ex.getReason() : "CONTENT_REJECTED";
        if (policyError) {
            leaseService.failPermanent(jobId, leaseToken, reason, true);
        } else {
            leaseService.scheduleRetry(jobId, leaseToken, reason);
        }
    }

    private List<RenderedArtifact> buildArtifacts(MediaUpload upload, Path snapshot, Path workDir)
            throws IOException, InterruptedException {
        List<RenderedArtifact> results = new ArrayList<>();
        for (MediaRenditionProcessor processor : renditionProcessors) {
            if (processor.supports(upload.getKind())) {
                results.addAll(processor.process(snapshot, workDir));
            }
        }
        return results;
    }

    private List<PublishedObject> publishArtifacts(
            MediaUpload upload, UUID attemptToken, List<RenderedArtifact> artifacts) {
        boolean isPublicListingMedia = upload.getPurpose() == UploadPurpose.LISTING;
        String bucket = isPublicListingMedia ? properties.getPublicBucket() : properties.getPrivateBucket();

        record Candidate(UUID objectId, String key, RenderedArtifact artifact) {}
        List<Candidate> candidates = new ArrayList<>(artifacts.size());
        for (RenderedArtifact artifact : artifacts) {
            String key = buildArtifactKey(upload, attemptToken, artifact);
            UUID objectId = leaseService.registerCandidate(
                    upload.getId(), bucket, key, artifact.role(), attemptToken, artifact);
            candidates.add(new Candidate(objectId, key, artifact));
        }

        // PUT song song display.mp4 và thumbnail.webp kèm tag status=temp để S3 Lifecycle tự dọn nếu không bind
        List<CompletableFuture<PublishedObject>> futures = candidates.stream()
                .map(c -> CompletableFuture.supplyAsync(() -> {
                    storage.writeWithTags(
                            bucket,
                            c.key(),
                            c.artifact().file(),
                            c.artifact().mimeType(),
                            isPublicListingMedia,
                            UploadObjectStorage.TEMP_OBJECT_TAGS);
                    return new PublishedObject(c.objectId(), c.artifact().role(), bucket, c.key(), c.artifact());
                }, virtualExecutor))
                .toList();

        return futures.stream().map(CompletableFuture::join).toList();
    }

    private String buildArtifactKey(MediaUpload upload, UUID attemptToken, RenderedArtifact artifact) {
        String prefix = upload.getPurpose() == UploadPurpose.CHAT ? "available" : "listings";
        String ext = artifact.role() == ObjectRole.THUMBNAIL ? ".webp" : ".mp4";
        return prefix + "/" + upload.getId() + "/" + attemptToken + "/" + artifact.role().name().toLowerCase() + ext;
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
}
