package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.listing.entity.MarketPost;
import com.chosinhvien.backend.media.common.*;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.MediaUploadStatusResponse;
import com.chosinhvien.backend.media.dto.response.ObjectStat;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.entity.MediaAsset;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.mapper.MediaStatusMapper;
import com.chosinhvien.backend.media.repository.MediaAssetRepository;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.*;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MediaSyncFastPathAndBindingTest {

    private UploadCapacityGuard capacityGuard;
    private UploadRateLimiter rateLimiter;
    private UploadInitStore initStore;
    private UploadConfirmStore confirmStore;
    private UploadAuthorization authorization;
    private UploadCancellationService cancellationService;
    private ImageMagicByteDetector imageMagicDetector;
    private FileHeaderSecurityValidator fileHeaderValidator;
    private ImageFastPathProcessor imageProcessor;
    private UploadObjectStorage storage;
    private MediaUploadProperties properties;
    private MediaUploadServiceImpl uploadService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        capacityGuard = mock(UploadCapacityGuard.class);
        rateLimiter = mock(UploadRateLimiter.class);
        initStore = mock(UploadInitStore.class);
        confirmStore = mock(UploadConfirmStore.class);
        authorization = mock(UploadAuthorization.class);
        cancellationService = mock(UploadCancellationService.class);
        imageMagicDetector = mock(ImageMagicByteDetector.class);
        fileHeaderValidator = mock(FileHeaderSecurityValidator.class);
        imageProcessor = mock(ImageFastPathProcessor.class);
        storage = mock(UploadObjectStorage.class);
        properties = new MediaUploadProperties();
        properties.setTemporaryDirectory(tempDir);

        uploadService = new MediaUploadServiceImpl(
                capacityGuard,
                rateLimiter,
                initStore,
                confirmStore,
                authorization,
                cancellationService,
                imageMagicDetector,
                fileHeaderValidator,
                imageProcessor,
                storage,
                new MediaStatusMapper(),
                properties,
                Clock.fixed(Instant.parse("2026-12-15T12:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void confirmImageRunsSyncFastPathWithTempTagAndZeroRabbitMq() throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID uploadId = UUID.randomUUID();
        MediaUpload upload = MediaUpload.builder()
                .id(uploadId)
                .ownerId(ownerId)
                .purpose(UploadPurpose.LISTING)
                .kind(UploadKind.IMAGE)
                .status(UploadStatus.PENDING_UPLOAD)
                .filename("photo.jpg")
                .declaredType("image/jpeg")
                .sourceSize(2048)
                .sourceBucket("media-quarantine")
                .sourceKey("quarantine/s/1")
                .build();

        Path displayFile = tempDir.resolve("out-display.webp");
        Files.writeString(displayFile, "webp");
        RenderedArtifact display = new RenderedArtifact(
                ObjectRole.DISPLAY, displayFile, "image/webp", 4, "a".repeat(64), 800, 600, null);

        when(authorization.upload(ownerId, uploadId, false)).thenReturn(upload);
        when(storage.stat(upload)).thenReturn(new ObjectStat(2048, "image/jpeg", "v1"));
        when(storage.read("media-quarantine", "quarantine/s/1", "v1"))
                .thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(imageMagicDetector.streamVerifiedToFile(any(), eq("image/jpeg"), eq(2048L), any()))
                .thenReturn("image/jpeg");
        when(imageProcessor.process(any(), any(), eq(UploadPurpose.LISTING))).thenReturn(List.of(display));

        MediaUpload readyUpload = MediaUpload.builder()
                .id(uploadId)
                .ownerId(ownerId)
                .purpose(UploadPurpose.LISTING)
                .kind(UploadKind.IMAGE)
                .status(UploadStatus.READY)
                .filename("photo.jpg")
                .sourceSize(2048)
                .build();
        when(confirmStore.commitSyncReady(eq(ownerId), eq(uploadId), any(), any(), anyList())).thenReturn(readyUpload);

        MediaUploadStatusResponse res = uploadService.confirm(ownerId, uploadId);

        assertEquals(UploadStatus.READY, res.status());
        verify(storage).writeWithTags(
                eq(properties.getPublicBucket()),
                contains(".webp"),
                eq(displayFile),
                eq("image/webp"),
                eq(true),
                eq(UploadObjectStorage.TEMP_OBJECT_TAGS));
        verify(confirmStore).commitSyncReady(eq(ownerId), eq(uploadId), any(), any(), anyList());
        verify(confirmStore, never()).confirm(any(), any(), any());
    }

    @Test
    void confirmFileUses8KbRangeCheckAndServerSideCopyWithZeroFullDownload() {
        UUID ownerId = UUID.randomUUID();
        UUID uploadId = UUID.randomUUID();
        MediaUpload upload = MediaUpload.builder()
                .id(uploadId)
                .ownerId(ownerId)
                .purpose(UploadPurpose.CHAT)
                .kind(UploadKind.FILE)
                .status(UploadStatus.PENDING_UPLOAD)
                .filename("doc.pdf")
                .declaredType("application/pdf")
                .sourceSize(50_000)
                .sourceBucket("media-quarantine")
                .sourceKey("quarantine/s/2")
                .build();

        byte[] header = "%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII);
        when(authorization.upload(ownerId, uploadId, false)).thenReturn(upload);
        when(storage.stat(upload)).thenReturn(new ObjectStat(50_000, "application/pdf", "v2"));
        when(storage.readRange("media-quarantine", "quarantine/s/2", "v2", 0L, 8192L)).thenReturn(header);

        MediaUpload readyUpload = MediaUpload.builder()
                .id(uploadId)
                .ownerId(ownerId)
                .kind(UploadKind.FILE)
                .status(UploadStatus.READY)
                .filename("doc.pdf")
                .sourceSize(50_000)
                .build();
        when(confirmStore.commitSyncReady(eq(ownerId), eq(uploadId), any(), any(), anyList())).thenReturn(readyUpload);

        MediaUploadStatusResponse res = uploadService.confirm(ownerId, uploadId);

        assertEquals(UploadStatus.READY, res.status());
        verify(fileHeaderValidator).validateHeader(header, "application/pdf", "doc.pdf");
        verify(storage).copyObjectWithTags(
                eq("media-quarantine"),
                eq("quarantine/s/2"),
                eq("v2"),
                eq(properties.getPrivateBucket()),
                contains("/original"),
                eq("application/pdf"),
                eq(UploadObjectStorage.TEMP_OBJECT_TAGS));
        verify(storage, never()).read(any(), any(), any());
        verify(confirmStore, never()).confirm(any(), any(), any());
    }

    @Test
    void confirmVideoRoutesToAsyncVideoQueue() {
        UUID ownerId = UUID.randomUUID();
        UUID uploadId = UUID.randomUUID();
        MediaUpload upload = MediaUpload.builder()
                .id(uploadId)
                .ownerId(ownerId)
                .kind(UploadKind.VIDEO)
                .status(UploadStatus.PENDING_UPLOAD)
                .filename("clip.mp4")
                .declaredType("video/mp4")
                .sourceSize(15_000_000)
                .sourceBucket("media-quarantine")
                .sourceKey("quarantine/s/3")
                .build();

        ObjectStat stat = new ObjectStat(15_000_000, "video/mp4", "v3");
        when(authorization.upload(ownerId, uploadId, false)).thenReturn(upload);
        when(storage.stat(upload)).thenReturn(stat);
        MediaUpload processing = MediaUpload.builder()
                .id(uploadId)
                .kind(UploadKind.VIDEO)
                .status(UploadStatus.PROCESSING)
                .filename("clip.mp4")
                .sourceSize(15_000_000)
                .build();
        when(confirmStore.confirm(ownerId, uploadId, stat)).thenReturn(processing);

        MediaUploadStatusResponse res = uploadService.confirm(ownerId, uploadId);

        assertEquals(UploadStatus.PROCESSING, res.status());
        verify(confirmStore).confirm(ownerId, uploadId, stat);
        verify(confirmStore, never()).commitSyncReady(any(), any(), any(), any(), any());
    }

    @Test
    void listingBindingUsesBatchQueriesAndClearsTempTagsWithoutNPlusOne() {
        MediaUploadRepository uploadRepo = mock(MediaUploadRepository.class);
        UploadSessionRepository sessionRepo = mock(UploadSessionRepository.class);
        MediaAssetRepository assetRepo = mock(MediaAssetRepository.class);
        MediaObjectRepository objectRepo = mock(MediaObjectRepository.class);
        MediaObjectTagSyncService tagSync = mock(MediaObjectTagSyncService.class);

        MediaListingBindingServiceImpl bindingService = new MediaListingBindingServiceImpl(
                uploadRepo, sessionRepo, assetRepo, objectRepo, tagSync);

        UUID ownerId = UUID.randomUUID();
        UUID postId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID a1 = UUID.randomUUID();
        UUID a2 = UUID.randomUUID();

        UploadSession session = UploadSession.builder()
                .id(sessionId)
                .ownerId(ownerId)
                .purpose(UploadPurpose.LISTING)
                .closed(false)
                .expiresAt(Instant.now().plusSeconds(600))
                .build();

        MediaUpload u1 = MediaUpload.builder()
                .id(UUID.randomUUID()).sessionId(sessionId).ownerId(ownerId)
                .purpose(UploadPurpose.LISTING).kind(UploadKind.IMAGE).status(UploadStatus.READY)
                .mediaAssetId(a1).build();
        MediaUpload u2 = MediaUpload.builder()
                .id(UUID.randomUUID()).sessionId(sessionId).ownerId(ownerId)
                .purpose(UploadPurpose.LISTING).kind(UploadKind.IMAGE).status(UploadStatus.READY)
                .mediaAssetId(a2).build();

        MediaObject o1 = MediaObject.builder().id(UUID.randomUUID()).uploadId(u1.getId())
                .bucket("listing-images").objectKey("k1").retained(true).build();
        MediaObject o2 = MediaObject.builder().id(UUID.randomUUID()).uploadId(u2.getId())
                .bucket("listing-images").objectKey("k2").retained(true).build();

        MarketPost post = MarketPost.builder().mediaList(new HashSet<>()).build();
        post.setId(postId);

        when(uploadRepo.findByMediaAssetIdIn(anyCollection())).thenReturn(List.of(u1, u2));
        when(sessionRepo.lockAllByIdInOrderById(anyCollection())).thenReturn(List.of(session));
        when(uploadRepo.lockAllByIdInOrderById(anyCollection())).thenReturn(List.of(u1, u2));
        when(objectRepo.findByUploadIdInOrderById(anyCollection())).thenReturn(List.of(o1, o2));
        when(assetRepo.getReferenceById(a1)).thenReturn(MediaAsset.builder().id(a1).build());
        when(assetRepo.getReferenceById(a2)).thenReturn(MediaAsset.builder().id(a2).build());

        bindingService.replace(post, ownerId, List.of(a1, a2));

        assertEquals(2, post.getMediaList().size());
        verify(uploadRepo, times(1)).findByMediaAssetIdIn(anyCollection());
        verify(sessionRepo, times(1)).lockAllByIdInOrderById(anyCollection());
        verify(uploadRepo, times(1)).lockAllByIdInOrderById(anyCollection());
        verify(objectRepo, times(1)).findByUploadIdInOrderById(anyCollection());
        verify(uploadRepo, never()).findByMediaAssetId(any());
        verify(uploadRepo, never()).lock(any());
        verify(sessionRepo, never()).lock(any());
        verify(tagSync).clearTempTagsAfterCommit(argThat(c -> c.size() == 2));
    }
}
