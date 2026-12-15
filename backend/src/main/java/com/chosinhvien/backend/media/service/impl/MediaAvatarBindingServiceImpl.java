package com.chosinhvien.backend.media.service.impl;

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
import com.chosinhvien.backend.media.service.MediaAvatarBindingService;
import com.chosinhvien.backend.media.service.MediaObjectTagSyncService;
import com.chosinhvien.backend.media.service.MediaUrlResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Gắn ảnh đại diện dùng chung pipeline Media Upload (batch lock không N+1 + đồng bộ tag S3 status=temp).
 */
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Service
@RequiredArgsConstructor
public class MediaAvatarBindingServiceImpl implements MediaAvatarBindingService {

    private final MediaUploadRepository mediaUploadRepository;
    private final UploadSessionRepository uploadSessionRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final MediaObjectRepository mediaObjectRepository;
    private final MediaObjectTagSyncService tagSyncService;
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

        // Batch lock SESSION -> UPLOAD theo UUID tăng dần
        List<UUID> sessionIds = all.stream().map(MediaUpload::getSessionId).distinct().sorted().toList();
        Map<UUID, UploadSession> sessionsById = uploadSessionRepository.lockAllByIdInOrderById(sessionIds).stream()
                .collect(Collectors.toMap(UploadSession::getId, Function.identity()));

        List<UUID> uploadIds = all.stream().map(MediaUpload::getId).distinct().sorted().toList();
        Map<UUID, MediaUpload> locked = mediaUploadRepository.lockAllByIdInOrderById(uploadIds).stream()
                .collect(Collectors.toMap(MediaUpload::getId, Function.identity()));

        MediaUpload target = locked.get(targetRef.getId());
        UploadSession session = sessionsById.get(target.getSessionId());

        boolean alreadyOwnedAsAvatar = userId.equals(target.getAvatarUserId());
        Instant now = Instant.now();
        if (target.getPurpose() != UploadPurpose.LISTING
                || target.getKind() != UploadKind.IMAGE
                || !userId.equals(target.getOwnerId())
                || target.getStatus() != UploadStatus.READY
                || target.getListingId() != null
                || (target.getAvatarUserId() != null && !alreadyOwnedAsAvatar)
                || (!alreadyOwnedAsAvatar && (session == null || session.isClosed() || !now.isBefore(session.getExpiresAt())))) {
            throw MediaException.conflict("MEDIA_NOT_READY_OR_ALREADY_BOUND");
        }

        target.setAvatarUserId(userId);

        List<UUID> releasedIds = new ArrayList<>();
        for (MediaUpload prevRef : previousRefs) {
            if (prevRef.getId().equals(target.getId())) {
                continue;
            }
            MediaUpload prev = locked.get(prevRef.getId());
            prev.setAvatarUserId(null);
            prev.setStatus(UploadStatus.EXPIRED);
            releasedIds.add(prev.getId());
        }

        // Batch tải MediaObject để xóa tag status=temp cho avatar mới và gắn lại status=temp cho avatar cũ
        List<UUID> tagUploadIds = new ArrayList<>(releasedIds.size() + 1);
        tagUploadIds.add(target.getId());
        tagUploadIds.addAll(releasedIds);

        Set<UUID> releasedSet = new HashSet<>(releasedIds);
        List<MediaObject> toClearTemp = new ArrayList<>();
        List<MediaObject> toMarkTemp = new ArrayList<>();
        for (MediaObject obj : mediaObjectRepository.findByUploadIdInOrderById(tagUploadIds)) {
            if (target.getId().equals(obj.getUploadId()) && obj.isRetained()) {
                toClearTemp.add(obj);
            } else if (releasedSet.contains(obj.getUploadId())) {
                obj.setRetained(false);
                obj.setDeleteRequested(true);
                obj.setDeleteAfter(now);
                toMarkTemp.add(obj);
            }
        }
        tagSyncService.clearTempTagsAfterCommit(toClearTemp);
        tagSyncService.markTempTagsAfterCommit(toMarkTemp);

        MediaAsset asset = mediaAssetRepository.findById(mediaAssetId)
                .orElseThrow(() -> MediaException.conflict("MEDIA_ASSET_NOT_FOUND"));
        return mediaUrlResolver.resolveUrl(asset.getObjectKey());
    }
}
