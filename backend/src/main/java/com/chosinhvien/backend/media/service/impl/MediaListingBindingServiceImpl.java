package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.listing.entity.MarketPost;
import com.chosinhvien.backend.listing.entity.MarketPostMedia;
import com.chosinhvien.backend.listing.entity.MarketPostMediaId;
import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.MediaAssetRepository;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.MediaListingBindingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/** Gắn media dùng chung cho create/update; caller giữ khóa bài trước SESSION → UPLOAD. dùng chung cho cả tạo, update, gỡ media khi xóa bài */
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression(
        "${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Service
@RequiredArgsConstructor
public class MediaListingBindingServiceImpl implements MediaListingBindingService {

    private final MediaUploadRepository mediaUploadRepository;
    private final UploadSessionRepository uploadSessionRepository;
    private final MediaAssetRepository assets;
    private final MediaObjectRepository objects;
    @Override
    public void replace(MarketPost post, UUID owner, List<UUID> requested) {
        if (requested == null || requested.size() > 15
                || requested.stream().anyMatch(Objects::isNull) || new HashSet<>(requested).size() != requested.size())
            throw MediaException.invalid("INVALID_MEDIA_LIST");

        List<MediaUpload> mediaUploads = requested.stream().map(r -> mediaUploadRepository.findByMediaAssetId(r)
                .orElseThrow(() ->
                        MediaException.conflict(
                                "MEDIA_NOT_MIGRATED"))).toList();

        List<MediaUpload> mediaUploadOlds = post.getMediaList().stream()
                .map(m -> mediaUploadRepository.findByMediaAssetId(m.getMediaAsset().getId()).orElseThrow(
                        () ->
                                MediaException.conflict(
                                        "MEDIA_NOT_MIGRATED")))
                .toList();

        List<MediaUpload> all = new ArrayList<>(mediaUploads);

        all.addAll(mediaUploadOlds);

        // lấy ra lock lần lượt theo SESSION -> UPLOAD
        all.stream().map(MediaUpload::getSessionId)
                .distinct()
                .sorted()
                .forEach(id -> uploadSessionRepository.lock(id).orElseThrow());

        Map<UUID, MediaUpload> locked = new HashMap<UUID, MediaUpload>();
        all.stream()
                .map(MediaUpload::getId)
                .distinct()
                .sorted()
                .forEach(id -> locked.put(id, mediaUploadRepository.lock(id).orElseThrow()));


        for(MediaUpload m : mediaUploads){
            MediaUpload me = locked.get(m.getId());

            UploadSession up = uploadSessionRepository.findById(m.getSessionId()).orElseThrow();

            boolean alreadyHere = post.getId().equals(me.getListingId());

            if (me.getPurpose() != UploadPurpose.LISTING
                    || !owner.equals(me.getOwnerId())
                    || me.getStatus() != UploadStatus.READY
                    || me.getAvatarUserId() != null
                    || (me.getListingId() != null && !alreadyHere)
                    || (!alreadyHere
                    && (up.isClosed()
                    || !Instant.now().isBefore(up.getExpiresAt()))))
                throw MediaException.conflict("MEDIA_NOT_READY_OR_ALREADY_BOUND");
            me.setListingId(post.getId());
        }

        // xóa các media cũ bị gỡ bỏ
        for (var ref : mediaUploadOlds)
            if (!requested.contains(ref.getMediaAssetId())) release(locked.get(ref.getId()));

        // Giữ link còn dùng để tránh DELETE+INSERT cùng khóa composite trong một flush.
        post.getMediaList().removeIf(link -> !requested.contains(link.getMediaAsset().getId()));

        // sắp xếp lại thứ tự
        for(int i = 0; i< requested.size(); i++){
            UUID id = requested.get(i);

            Optional<MarketPostMedia> existing = post.getMediaList().stream().filter(m -> m.getMediaAsset().getId().equals(id)).findFirst();

            if(existing.isPresent()) existing.get().setSortOrder(i);
            else{
                post.getMediaList().add(
                        MarketPostMedia.builder()
                                .id(new MarketPostMediaId())
                                .marketPost(post)
                                .mediaAsset(assets.getReferenceById(id))
                                .sortOrder(i)
                                .build());
            }
        }
    }

    @Override
    public void releaseAll(MarketPost post) {
        replace(post, post.getSeller().getId(), List.of());
    }

    // gỡ các old
    private void release(MediaUpload upload) {
        upload.setListingId(null);
        upload.setStatus(UploadStatus.DELETING);
        assets.findById(upload.getMediaAssetId())
                .ifPresent(
                        asset ->
                                asset.setStatus(
                                        com.chosinhvien.backend.media.common.MediaStatus.DELETED));
        for (var object : objects.findByUploadIdOrderById(upload.getId())) {
            object.setRetained(false);
            object.setDeleteRequested(true);
            object.setDeleteAfter(Instant.now());
        }
    }
}
