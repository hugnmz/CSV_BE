package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.common.exception.ErrorCode;
import com.chosinhvien.backend.media.common.*;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.request.InitMediaUploadRequest;
import com.chosinhvien.backend.media.dto.response.MediaUploadStatusResponse;
import com.chosinhvien.backend.media.dto.response.ObjectStat;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.dto.response.UploadCredentialsResponse;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.mapper.MediaStatusMapper;
import com.chosinhvien.backend.media.model.PublishedObject;
import com.chosinhvien.backend.media.service.*;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.stream.Stream;

/**
 * Orchestrator điều phối Direct Upload lên S3/MinIO:
 * - Batch init + nhúng sẵn POST Policy credentials (không cần gọi thêm /upload-credentials cho file <= 10 MiB).
 * - Confirm đồng bộ Fast-Path cho IMAGE (Semaphore + 12-byte RAM + libvips WebP + parallel PUT status=temp)
 *   và FILE (8 KB Range GET + S3 Server-Side copyObject status=temp).
 * - Confirm bất đồng bộ cho VIDEO (RabbitMQ media.video).
 */
@Service
@Slf4j
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class MediaUploadServiceImpl implements MediaUploadService {

    private static final long FILE_HEADER_INSPECT_BYTES = 8192L;

    private final UploadCapacityGuard capacityGuard;
    private final UploadRateLimiter rateLimiter;
    private final UploadInitStore initStore;
    private final UploadConfirmStore confirmStore;
    private final UploadAuthorization authorization;
    private final UploadCancellationService cancellationService;
    private final ImageMagicByteDetector imageMagicDetector;
    private final FileHeaderSecurityValidator fileHeaderValidator;
    private final ImageFastPathProcessor imageProcessor;
    private final UploadObjectStorage storage;
    private final MediaStatusMapper statusMapper;
    private final MediaUploadProperties properties;
    private final Clock clock;
    private final Semaphore imageSemaphore;
    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public MediaUploadServiceImpl(
            UploadCapacityGuard capacityGuard,
            UploadRateLimiter rateLimiter,
            UploadInitStore initStore,
            UploadConfirmStore confirmStore,
            UploadAuthorization authorization,
            UploadCancellationService cancellationService,
            ImageMagicByteDetector imageMagicDetector,
            FileHeaderSecurityValidator fileHeaderValidator,
            ImageFastPathProcessor imageProcessor,
            UploadObjectStorage storage,
            MediaStatusMapper statusMapper,
            MediaUploadProperties properties,
            @Qualifier("mediaClock") Clock clock) {
        this.capacityGuard = capacityGuard;
        this.rateLimiter = rateLimiter;
        this.initStore = initStore;
        this.confirmStore = confirmStore;
        this.authorization = authorization;
        this.cancellationService = cancellationService;
        this.imageMagicDetector = imageMagicDetector;
        this.fileHeaderValidator = fileHeaderValidator;
        this.imageProcessor = imageProcessor;
        this.storage = storage;
        this.statusMapper = statusMapper;
        this.properties = properties;
        this.clock = clock;
        this.imageSemaphore = new Semaphore(Math.max(1, properties.getImageMaxConcurrency()));
    }

    @Override
    public MediaUploadStatusResponse init(UUID ownerId, InitMediaUploadRequest request) {
        return initBatch(ownerId, List.of(request)).getFirst();
    }

    @Override
    public List<MediaUploadStatusResponse> initBatch(UUID ownerId, List<InitMediaUploadRequest> requests) {
        capacityGuard.requireCapacity();
        rateLimiter.checkAndConsume(ownerId, requests.size());

        List<MediaUpload> uploads = initStore.initializeBatch(ownerId, requests);
        List<MediaUploadStatusResponse> responses = new ArrayList<>(uploads.size());

        for (MediaUpload upload : uploads) {
            if (upload.getMode() == TransferMode.MULTIPART && upload.getMultipartId() == null) {
                String multipartId = storage.initiateMultipart(upload);
                upload = confirmStore.saveMultipartId(upload.getId(), multipartId);
            }

            UploadCredentialsResponse embeddedCredentials = null;
            if (upload.getStatus() == UploadStatus.PENDING_UPLOAD) {
                Instant expiresAt = upload.getCredentialExpiresAt() != null
                        ? upload.getCredentialExpiresAt()
                        : clock.instant().plus(properties.getCredentialTtl());
                embeddedCredentials = storage.credentials(upload, expiresAt);
            }
            responses.add(statusMapper.response(upload, embeddedCredentials));
        }

        return responses;
    }

    @Override
    public UploadCredentialsResponse credentials(UUID ownerId, UUID uploadId) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, false);
        UploadSession session = authorization.session(ownerId, upload.getSessionId(), false);
        Instant now = clock.instant();

        if (upload.getStatus() != UploadStatus.PENDING_UPLOAD) {
            throw MediaException.conflict("UPLOAD_NOT_PENDING");
        }
        if (session.isClosed()) {
            throw MediaException.conflict("UPLOAD_CANCELLED");
        }
        if (!now.isBefore(session.getExpiresAt())) {
            throw MediaException.conflict("UPLOAD_EXPIRED");
        }

        if (upload.getMode() == TransferMode.MULTIPART && upload.getMultipartId() == null) {
            String multipartId = storage.initiateMultipart(upload);
            upload = confirmStore.saveMultipartId(upload.getId(), multipartId);
        }

        Instant expiresAt = now.plus(properties.getCredentialTtl());
        if (expiresAt.isAfter(session.getExpiresAt())) {
            expiresAt = session.getExpiresAt();
        }
        upload = confirmStore.updateCredentialExpiry(ownerId, uploadId, expiresAt);
        return storage.credentials(upload, expiresAt);
    }

    @Override
    public MediaUploadStatusResponse confirm(UUID ownerId, UUID uploadId) {
        MediaUpload current = authorization.upload(ownerId, uploadId, false);
        if (current.getStatus() == UploadStatus.PROCESSING || current.getStatus() == UploadStatus.READY) {
            return statusMapper.response(current);
        }

        ObjectStat stat = storage.stat(current);
        if (stat == null || stat.size() <= 0) {
            throw MediaException.conflict("FILE_NOT_UPLOADED");
        }
        if (stat.size() != current.getSourceSize()) {
            confirmStore.markSyncRejected(ownerId, uploadId, "SOURCE_CHANGED");
            throw MediaException.rejected("SOURCE_CHANGED");
        }

        return switch (current.getKind()) {
            case IMAGE -> confirmImageSync(ownerId, current, stat);
            case FILE -> confirmFileSync(ownerId, current, stat);
            case VIDEO -> statusMapper.response(confirmStore.confirm(ownerId, uploadId, stat));
        };
    }

    private MediaUploadStatusResponse confirmImageSync(UUID ownerId, MediaUpload upload, ObjectStat stat) {
        boolean acquired = false;
        Path workDir = null;
        try {
            acquired = imageSemaphore.tryAcquire(
                    properties.getImageAcquireTimeout().toMillis(), TimeUnit.MILLISECONDS);
            if (!acquired) {
                throw MediaException.unavailable();
            }

            Files.createDirectories(properties.getTemporaryDirectory());
            workDir = Files.createTempDirectory(properties.getTemporaryDirectory(), "img-fast-");
            Path sourceFile = workDir.resolve("source.bin");

            // 1. Stream từ quarantine + kiểm tra 12-byte magic bytes trên RAM (ngắt ngay nếu giả mạo)
            try (InputStream in = storage.read(upload.getSourceBucket(), upload.getSourceKey(), stat.version())) {
                imageMagicDetector.streamVerifiedToFile(
                        in, upload.getDeclaredType(), upload.getSourceSize(), sourceFile);
            }

            // 2. Xử lý CDR bằng libvips (vipsheader <= 40 MP + vipsthumbnail WebP VIPS_BLOCK_UNTRUSTED=1)
            List<RenderedArtifact> artifacts = imageProcessor.process(sourceFile, workDir, upload.getPurpose());

            // 3. PUT song song các thành phẩm WebP lên bucket đích kèm tag status=temp
            UUID attemptToken = UUID.randomUUID();
            boolean isPublicListing = upload.getPurpose() == UploadPurpose.LISTING;
            String targetBucket = isPublicListing ? properties.getPublicBucket() : properties.getPrivateBucket();
            String prefix = upload.getPurpose() == UploadPurpose.CHAT ? "available" : "listings";

            List<CompletableFuture<PublishedObject>> putFutures = artifacts.stream()
                    .map(artifact -> CompletableFuture.supplyAsync(() -> {
                        String key = prefix + "/" + upload.getId() + "/" + attemptToken + "/"
                                + artifact.role().name().toLowerCase() + ".webp";
                        storage.writeWithTags(
                                targetBucket,
                                key,
                                artifact.file(),
                                artifact.mimeType(),
                                isPublicListing,
                                UploadObjectStorage.TEMP_OBJECT_TAGS);
                        return new PublishedObject(null, artifact.role(), targetBucket, key, artifact);
                    }, virtualExecutor))
                    .toList();

            List<PublishedObject> published = putFutures.stream().map(CompletableFuture::join).toList();

            // 4. Commit READY / AVAILABLE trong 1 DB transaction ngắn
            MediaUpload ready = confirmStore.commitSyncReady(ownerId, upload.getId(), stat, attemptToken, published);
            return statusMapper.response(ready);
        } catch (CompletionException ex) {
            if (ex.getCause() instanceof MediaException me) {
                handleSyncMediaException(ownerId, upload.getId(), me);
                throw me;
            }
            throw MediaException.unavailable();
        } catch (MediaException ex) {
            handleSyncMediaException(ownerId, upload.getId(), ex);
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw MediaException.unavailable();
        } catch (IOException ex) {
            log.warn("Lỗi I/O khi xử lý ảnh đồng bộ uploadId={}", upload.getId(), ex);
            throw MediaException.unavailable();
        } finally {
            deleteQuietly(workDir);
            if (acquired) {
                imageSemaphore.release();
            }
        }
    }

    private MediaUploadStatusResponse confirmFileSync(UUID ownerId, MediaUpload upload, ObjectStat stat) {
        try {
            // 1. Đọc duy nhất 8 KB đầu tiên trên RAM để chặn file thực thi/script giả danh
            long readLen = Math.min(FILE_HEADER_INSPECT_BYTES, stat.size());
            byte[] header = storage.readRange(
                    upload.getSourceBucket(), upload.getSourceKey(), stat.version(), 0L, readLen);
            fileHeaderValidator.validateHeader(header, upload.getDeclaredType(), upload.getFilename());

            // 2. S3 Server-Side Copy nội bộ (0 byte qua RAM Backend) sang chat-private kèm tag status=temp
            UUID attemptToken = UUID.randomUUID();
            String prefix = upload.getPurpose() == UploadPurpose.CHAT ? "available" : "listings";
            String dstBucket = properties.getPrivateBucket();
            String dstKey = prefix + "/" + upload.getId() + "/" + attemptToken + "/original";

            storage.copyObjectWithTags(
                    upload.getSourceBucket(),
                    upload.getSourceKey(),
                    stat.version(),
                    dstBucket,
                    dstKey,
                    upload.getDeclaredType(),
                    UploadObjectStorage.TEMP_OBJECT_TAGS);

            RenderedArtifact artifact = new RenderedArtifact(
                    ObjectRole.ORIGINAL,
                    null,
                    upload.getDeclaredType(),
                    stat.size(),
                    upload.getSourceSha256(),
                    null,
                    null,
                    null);
            PublishedObject published = new PublishedObject(null, ObjectRole.ORIGINAL, dstBucket, dstKey, artifact);

            // 3. Commit READY / AVAILABLE trong 1 DB transaction ngắn
            MediaUpload ready = confirmStore.commitSyncReady(
                    ownerId, upload.getId(), stat, attemptToken, List.of(published));
            return statusMapper.response(ready);
        } catch (MediaException ex) {
            handleSyncMediaException(ownerId, upload.getId(), ex);
            throw ex;
        }
    }

    private void handleSyncMediaException(UUID ownerId, UUID uploadId, MediaException ex) {
        if (ex.getErrorCode() == ErrorCode.MEDIA_REJECTED || ex.getErrorCode() == ErrorCode.MEDIA_INVALID) {
            String reason = ex.getReason() != null ? ex.getReason() : "CONTENT_REJECTED";
            confirmStore.markSyncRejected(ownerId, uploadId, reason);
        }
    }

    @Transactional(readOnly = true)
    @Override
    public MediaUploadStatusResponse status(UUID ownerId, UUID uploadId) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, false);
        return statusMapper.response(upload);
    }

    @Override
    public void cancel(UUID ownerId, UUID uploadId) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, false);
        cancellationService.cancel(ownerId, uploadId);

        if (upload.getMode() == TransferMode.MULTIPART && upload.getMultipartId() != null) {
            try {
                storage.abort(upload);
            } catch (Exception ex) {
                log.warn("Không thể abort multipart ngay khi cancel uploadId={}, S3 lifecycle sẽ tự dọn", uploadId, ex);
            }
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
