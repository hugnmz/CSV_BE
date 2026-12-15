package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.listing.entity.MarketPost;
import com.chosinhvien.backend.listing.entity.MarketPostMedia;
import com.chosinhvien.backend.listing.entity.MarketPostMediaId;
import com.chosinhvien.backend.media.common.MediaStatus;
import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.MediaAssetRepository;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.MediaListingBindingService;
import com.chosinhvien.backend.media.service.MediaObjectTagSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Gắn/gỡ media dùng chung cho tạo, cập nhật, xóa bài đăng.
 * Đã tối ưu hoàn toàn bằng batch query (không còn N+1) và đồng bộ tag S3 status=temp ở afterCommit.
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression(
        "${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Service
@RequiredArgsConstructor
public class MediaListingBindingServiceImpl implements MediaListingBindingService {

    private final MediaUploadRepository mediaUploadRepository;
    private final UploadSessionRepository uploadSessionRepository;
    private final MediaAssetRepository assets;
    private final MediaObjectRepository objects;
    private final MediaObjectTagSyncService tagSyncService;

    @Override
    public void replace(MarketPost post, UUID owner, List<UUID> requested) {
        if (requested == null || requested.size() > 15
                || requested.stream().anyMatch(Objects::isNull)
                || new HashSet<>(requested).size() != requested.size()) {
            throw MediaException.invalid("INVALID_MEDIA_LIST");
        }

        List<UUID> existingAssetIds = post.getMediaList().stream()
                .map(m -> m.getMediaAsset().getId())
                .toList();

        Set<UUID> allAssetIds = new LinkedHashSet<>(requested);
        allAssetIds.addAll(existingAssetIds);
        if (allAssetIds.isEmpty()) {
            return;
        }

        // Batch query 1: tải toàn bộ MediaUpload liên quan trong 1 câu SQL
        Map<UUID, MediaUpload> uploadsByAsset = mediaUploadRepository.findByMediaAssetIdIn(allAssetIds).stream()
                .collect(Collectors.toMap(MediaUpload::getMediaAssetId, Function.identity()));

        if (uploadsByAsset.size() != allAssetIds.size()) {
            throw MediaException.conflict("MEDIA_NOT_MIGRATED");
        }

        // Batch query 2: khóa toàn bộ UploadSession theo thứ tự UUID tăng dần (chống deadlock)
        List<UUID> sessionIds = uploadsByAsset.values().stream()
                .map(MediaUpload::getSessionId)
                .distinct()
                .sorted()
                .toList();
        Map<UUID, UploadSession> sessionsById = uploadSessionRepository.lockAllByIdInOrderById(sessionIds).stream()
                .collect(Collectors.toMap(UploadSession::getId, Function.identity()));

        // Batch query 3: khóa toàn bộ MediaUpload theo thứ tự UUID tăng dần
        List<UUID> uploadIds = uploadsByAsset.values().stream()
                .map(MediaUpload::getId)
                .distinct()
                .sorted()
                .toList();
        Map<UUID, MediaUpload> lockedUploads = mediaUploadRepository.lockAllByIdInOrderById(uploadIds).stream()
                .collect(Collectors.toMap(MediaUpload::getId, Function.identity()));

        Instant now = Instant.now();
        List<UUID> newlyBoundUploadIds = new ArrayList<>();
        for (UUID assetId : requested) {
            MediaUpload me = lockedUploads.get(uploadsByAsset.get(assetId).getId());
            UploadSession session = sessionsById.get(me.getSessionId());
            boolean alreadyHere = post.getId().equals(me.getListingId());

            if (me.getPurpose() != UploadPurpose.LISTING
                    || !owner.equals(me.getOwnerId())
                    || me.getStatus() != UploadStatus.READY
                    || me.getAvatarUserId() != null
                    || (me.getListingId() != null && !alreadyHere)
                    || (!alreadyHere && (session == null || session.isClosed() || !now.isBefore(session.getExpiresAt())))) {
                throw MediaException.conflict("MEDIA_NOT_READY_OR_ALREADY_BOUND");
            }

            if (!alreadyHere) {
                me.setListingId(post.getId());
                newlyBoundUploadIds.add(me.getId());
            }
        }

        // Xác định các media cũ bị gỡ bỏ khỏi bài đăng
        Set<UUID> requestedSet = new HashSet<>(requested);
        List<UUID> releasedUploadIds = new ArrayList<>();
        List<UUID> releasedAssetIds = new ArrayList<>();
        for (UUID oldAssetId : existingAssetIds) {
            if (!requestedSet.contains(oldAssetId)) {
                MediaUpload oldUpload = lockedUploads.get(uploadsByAsset.get(oldAssetId).getId());
                oldUpload.setListingId(null);
                oldUpload.setStatus(UploadStatus.DELETING);
                releasedUploadIds.add(oldUpload.getId());
                releasedAssetIds.add(oldAssetId);
            }
        }

        if (!releasedAssetIds.isEmpty()) {
            assets.findAllById(releasedAssetIds).forEach(asset -> asset.setStatus(MediaStatus.DELETED));
        }

        // Batch query 4: tải toàn bộ MediaObject liên quan để cập nhật trạng thái & đồng bộ tag S3
        List<UUID> tagTargetUploadIds = new ArrayList<>(newlyBoundUploadIds.size() + releasedUploadIds.size());
        tagTargetUploadIds.addAll(newlyBoundUploadIds);
        tagTargetUploadIds.addAll(releasedUploadIds);

        if (!tagTargetUploadIds.isEmpty()) {
            Set<UUID> newlyBoundSet = new HashSet<>(newlyBoundUploadIds);
            Set<UUID> releasedSet = new HashSet<>(releasedUploadIds);
            List<MediaObject> toClearTemp = new ArrayList<>();
            List<MediaObject> toMarkTemp = new ArrayList<>();

            for (MediaObject obj : objects.findByUploadIdInOrderById(tagTargetUploadIds)) {
                if (newlyBoundSet.contains(obj.getUploadId()) && obj.isRetained()) {
                    toClearTemp.add(obj);
                } else if (releasedSet.contains(obj.getUploadId())) {
                    obj.setRetained(false);
                    obj.setDeleteRequested(true);
                    obj.setDeleteAfter(now);
                    toMarkTemp.add(obj);
                }
            }

            // Đồng bộ tag S3/MinIO song song ngoài DB transaction sau khi commit
            tagSyncService.clearTempTagsAfterCommit(toClearTemp);
            tagSyncService.markTempTagsAfterCommit(toMarkTemp);
        }

        // Giữ link còn dùng để tránh DELETE+INSERT cùng khóa composite trong 1 flush
        post.getMediaList().removeIf(link -> !requestedSet.contains(link.getMediaAsset().getId()));
        Map<UUID, MarketPostMedia> existingLinksByAsset = post.getMediaList().stream()
                .collect(Collectors.toMap(link -> link.getMediaAsset().getId(), Function.identity()));

        for (int i = 0; i < requested.size(); i++) {
            UUID assetId = requested.get(i);
            MarketPostMedia existing = existingLinksByAsset.get(assetId);
            if (existing != null) {
                existing.setSortOrder(i);
            } else {
                post.getMediaList().add(
                        MarketPostMedia.builder()
                                .id(new MarketPostMediaId())
                                .marketPost(post)
                                .mediaAsset(assets.getReferenceById(assetId))
                                .sortOrder(i)
                                .build());
            }
        }
    }

    @Override
    public void releaseAll(MarketPost post) {
        replace(post, post.getSeller().getId(), List.of());
    }
}
