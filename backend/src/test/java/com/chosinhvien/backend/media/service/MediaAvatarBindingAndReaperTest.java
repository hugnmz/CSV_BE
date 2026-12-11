package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.entity.MediaAsset;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.MediaAssetRepository;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.impl.MediaAvatarBindingServiceImpl;
import com.chosinhvien.backend.media.worker.UploadSessionReaper;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MediaAvatarBindingAndReaperTest {

    @Mock private MediaUploadRepository uploadRepository;
    @Mock private UploadSessionRepository sessionRepository;
    @Mock private MediaAssetRepository assetRepository;
    @Mock private MediaObjectRepository objectRepository;
    @Mock private MediaUrlResolver urlResolver;
    @Mock private MessageRepository messageRepository;
    @Mock private ChatUploadBridge chatUploadBridge;

    private MediaAvatarBindingServiceImpl bindingService;
    private UploadSessionReaper reaper;
    private final Instant fixedNow = Instant.parse("2026-12-11T10:00:00Z");

    @BeforeEach
    void setUp() {
        bindingService = new MediaAvatarBindingServiceImpl(
                uploadRepository, sessionRepository, assetRepository, objectRepository, urlResolver
        );
        reaper = new UploadSessionReaper(
                sessionRepository, uploadRepository, objectRepository, messageRepository, chatUploadBridge,
                Clock.fixed(fixedNow, ZoneOffset.UTC)
        );
    }

    @Test
    void bindAvatar_validImage_bindsNewAndSchedulesCleanupForPreviousAvatar() {
        UUID userId = UUID.randomUUID();
        UUID newSessionId = UUID.randomUUID();
        UUID oldSessionId = UUID.randomUUID();
        UUID newUploadId = UUID.randomUUID();
        UUID oldUploadId = UUID.randomUUID();
        UUID newAssetId = UUID.randomUUID();

        MediaUpload newUpload = MediaUpload.builder()
                .sessionId(newSessionId)
                .ownerId(userId)
                .purpose(UploadPurpose.LISTING)
                .kind(UploadKind.IMAGE)
                .status(UploadStatus.READY)
                .mediaAssetId(newAssetId)
                .build();
        newUpload.setId(newUploadId);

        MediaUpload oldUpload = MediaUpload.builder()
                .sessionId(oldSessionId)
                .ownerId(userId)
                .purpose(UploadPurpose.LISTING)
                .kind(UploadKind.IMAGE)
                .status(UploadStatus.READY)
                .avatarUserId(userId)
                .build();
        oldUpload.setId(oldUploadId);

        UploadSession newSession = UploadSession.builder()
                .ownerId(userId)
                .purpose(UploadPurpose.LISTING)
                .closed(false)
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        newSession.setId(newSessionId);

        UploadSession oldSession = UploadSession.builder()
                .ownerId(userId)
                .purpose(UploadPurpose.LISTING)
                .closed(true)
                .expiresAt(Instant.now().minusSeconds(60))
                .build();
        oldSession.setId(oldSessionId);

        MediaObject oldObj = MediaObject.builder().uploadId(oldUploadId).retained(true).deleteRequested(false).build();
        MediaAsset asset = MediaAsset.builder().objectKey("public/avatars/a.webp").build();
        asset.setId(newAssetId);

        when(uploadRepository.findByMediaAssetId(newAssetId)).thenReturn(Optional.of(newUpload));
        when(uploadRepository.findByAvatarUserId(userId)).thenReturn(List.of(oldUpload));
        when(sessionRepository.lock(newSessionId)).thenReturn(Optional.of(newSession));
        when(sessionRepository.lock(oldSessionId)).thenReturn(Optional.of(oldSession));
        when(uploadRepository.lock(newUploadId)).thenReturn(Optional.of(newUpload));
        when(uploadRepository.lock(oldUploadId)).thenReturn(Optional.of(oldUpload));
        when(sessionRepository.findById(newSessionId)).thenReturn(Optional.of(newSession));
        when(objectRepository.findByUploadIdOrderById(oldUploadId)).thenReturn(List.of(oldObj));
        when(assetRepository.findById(newAssetId)).thenReturn(Optional.of(asset));
        when(urlResolver.resolveUrl("public/avatars/a.webp")).thenReturn("https://cdn.example/public/avatars/a.webp");

        String url = bindingService.bindAvatar(userId, newAssetId);

        assertEquals("https://cdn.example/public/avatars/a.webp", url);
        assertEquals(userId, newUpload.getAvatarUserId());
        assertNull(oldUpload.getAvatarUserId());
        assertEquals(UploadStatus.EXPIRED, oldUpload.getStatus());
        assertFalse(oldObj.isRetained());
        assertTrue(oldObj.isDeleteRequested());
    }

    @Test
    void bindAvatar_nonImageKind_throwsConflict() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID uploadId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();

        MediaUpload videoUpload = MediaUpload.builder()
                .sessionId(sessionId)
                .ownerId(userId)
                .purpose(UploadPurpose.LISTING)
                .kind(UploadKind.VIDEO)
                .status(UploadStatus.READY)
                .mediaAssetId(assetId)
                .build();
        videoUpload.setId(uploadId);

        UploadSession session = UploadSession.builder()
                .ownerId(userId)
                .purpose(UploadPurpose.LISTING)
                .closed(false)
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        session.setId(sessionId);

        when(uploadRepository.findByMediaAssetId(assetId)).thenReturn(Optional.of(videoUpload));
        when(uploadRepository.findByAvatarUserId(userId)).thenReturn(List.of());
        when(sessionRepository.lock(sessionId)).thenReturn(Optional.of(session));
        when(uploadRepository.lock(uploadId)).thenReturn(Optional.of(videoUpload));
        when(sessionRepository.findById(sessionId)).thenReturn(Optional.of(session));

        assertThrows(MediaException.class, () -> bindingService.bindAvatar(userId, assetId));
        assertNull(videoUpload.getAvatarUserId());
    }

    @Test
    void uploadSessionReaper_skipsBoundAvatarUpload() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID uploadId = UUID.randomUUID();

        UploadSession expiredSession = UploadSession.builder()
                .ownerId(userId)
                .purpose(UploadPurpose.LISTING)
                .closed(false)
                .expiresAt(fixedNow.minusSeconds(120))
                .build();
        expiredSession.setId(sessionId);

        MediaUpload boundAvatar = MediaUpload.builder()
                .sessionId(sessionId)
                .ownerId(userId)
                .purpose(UploadPurpose.LISTING)
                .kind(UploadKind.IMAGE)
                .status(UploadStatus.READY)
                .avatarUserId(userId)
                .build();
        boundAvatar.setId(uploadId);

        when(sessionRepository.findFirst100ByClosedFalseAndExpiresAtBeforeOrderByExpiresAt(fixedNow))
                .thenReturn(List.of(expiredSession));
        when(sessionRepository.lock(sessionId)).thenReturn(Optional.of(expiredSession));
        when(uploadRepository.findBySessionIdOrderById(sessionId)).thenReturn(List.of(boundAvatar));
        when(uploadRepository.lock(uploadId)).thenReturn(Optional.of(boundAvatar));

        reaper.reapExpiredSessions();

        assertTrue(expiredSession.isClosed());
        assertEquals(UploadStatus.READY, boundAvatar.getStatus());
        verify(objectRepository, never()).findByUploadIdOrderById(uploadId);
    }
}
