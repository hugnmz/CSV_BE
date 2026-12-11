package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.entity.MediaAsset;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.MediaAssetRepository;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.MediaAvatarBindingService;
import com.chosinhvien.backend.media.service.MediaUrlResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Gắn ảnh đại diện dùng chung pipeline Media Upload hiện có (purpose = LISTING, bucket public, ClamAV).
 * Tuân thủ thứ tự khóa cố định SESSION -> UPLOAD theo UUID tăng dần để chống deadlock với UploadSessionReaper.
 */
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Service
@RequiredArgsConstructor
public class MediaAvatarBindingServiceImpl implements MediaAvatarBindingService {

    private final MediaUploadRepository mediaUploadRepository;
    private final UploadSessionRepository uploadSessionRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final MediaObjectRepository mediaObjectRepository;
    private final MediaUrlResolver mediaUrlResolver;

    @Override
    public String bindAvatar(UUID userId, UUID mediaAssetId) {
        if (mediaAssetId == null) {
            throw MediaException.invalid("INVALID_AVATAR_MEDIA_ID");
        }

        MediaUpload targetRef = mediaUploadRepository.findByMediaAssetId(mediaAssetId)
                .orElseThrow(() -> MediaException.conflict("MEDIA_NOT_MIGRATED"));
        List<MediaUpload> previousRefs = mediaUploadRepository.findByAvatarUserId(userId);

        List<MediaUpload> all = new ArrayList<>(previousRefs.size() + 1);
        all.add(targetRef);
        all.addAll(previousRefs);

        // Khóa cố định theo thứ tự SESSION -> UPLOAD (UUID tăng dần)
        all.stream()
                .map(MediaUpload::getSessionId)
                .distinct()
                .sorted()
                .forEach(sessionId -> uploadSessionRepository.lock(sessionId).orElseThrow());

        Map<UUID, MediaUpload> locked = new HashMap<>();
        all.stream()
                .map(MediaUpload::getId)
                .distinct()
                .sorted()
                .forEach(uploadId -> locked.put(uploadId, mediaUploadRepository.lock(uploadId).orElseThrow()));

        MediaUpload target = locked.get(targetRef.getId());
        UploadSession session = uploadSessionRepository.findById(target.getSessionId()).orElseThrow();

        boolean alreadyOwnedAsAvatar = userId.equals(target.getAvatarUserId());
        if (target.getPurpose() != UploadPurpose.LISTING
                || target.getKind() != UploadKind.IMAGE
                || !userId.equals(target.getOwnerId())
                || target.getStatus() != UploadStatus.READY
                || target.getListingId() != null
                || (target.getAvatarUserId() != null && !alreadyOwnedAsAvatar)
                || (!alreadyOwnedAsAvatar && (session.isClosed() || !Instant.now().isBefore(session.getExpiresAt())))) {
            throw MediaException.conflict("MEDIA_NOT_READY_OR_ALREADY_BOUND");
        }

        target.setAvatarUserId(userId);

        // Giải phóng avatar cũ (nếu có) để MediaObjectCleanupWorker dọn khỏi MinIO
        Instant now = Instant.now();
        for (MediaUpload prevRef : previousRefs) {
            if (prevRef.getId().equals(target.getId())) {
                continue;
            }
            MediaUpload prev = locked.get(prevRef.getId());
            prev.setAvatarUserId(null);
            prev.setStatus(UploadStatus.EXPIRED);
            mediaObjectRepository.findByUploadIdOrderById(prev.getId()).forEach(obj -> {
                obj.setRetained(false);
                obj.setDeleteRequested(true);
                obj.setDeleteAfter(now);
            });
        }

        MediaAsset asset = mediaAssetRepository.findById(mediaAssetId)
                .orElseThrow(() -> MediaException.conflict("MEDIA_ASSET_NOT_FOUND"));
        return mediaUrlResolver.resolveUrl(asset.getObjectKey());
    }
}
