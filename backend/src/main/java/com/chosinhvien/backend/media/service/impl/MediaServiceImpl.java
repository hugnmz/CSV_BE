package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.exception.BadRequestException;
import com.chosinhvien.backend.common.exception.InputValidationException;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.common.exception.UnauthorizedException;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.media.common.MediaAssetType;
import com.chosinhvien.backend.media.common.MediaStatus;
import com.chosinhvien.backend.media.dto.request.CreateMediaUploadRequest;
import com.chosinhvien.backend.media.dto.response.CreateMediaUploadResponse;
import com.chosinhvien.backend.media.dto.response.MediaAssetResponse;
import com.chosinhvien.backend.media.entity.MediaAsset;
import com.chosinhvien.backend.media.mapper.MediaAssetMapper;
import com.chosinhvien.backend.media.repository.MediaAssetRepository;
import com.chosinhvien.backend.media.service.MediaService;

import com.chosinhvien.backend.media.storage.ObjectStorage;
import io.minio.StatObjectResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class MediaServiceImpl implements MediaService {

    private final UserRepository  userRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final ObjectStorage objectStorage;
    private final MediaAssetMapper mediaAssetMapper;

    private final Long MAX_IMAGE_SIZE = 50L * 1024 * 1024;

    @Override
    @Transactional
    public CreateMediaUploadResponse createUpload(CreateMediaUploadRequest request, UUID currentUserId) {


        User user = userRepository.findById(currentUserId).orElseThrow(() -> new NotFoundException("User", "userId", currentUserId));
        if(request.getFileSize() > MAX_IMAGE_SIZE){
            throw new InputValidationException("File Size", "Kích thước tệp tin khong được quá 50MB");
        }

        MediaAssetType mediaAssetType = determineAssetType(request.getMimeType());

        UUID mediaId = UUID.randomUUID();
        String objectKey =
                "media/"
                        + currentUserId
                        + "/"
                        + mediaId
                        + "/source";

        MediaAsset mediaAsset = createMedia(request, user, mediaId, objectKey);

        String presignedURL = objectStorage.generateUploadUrl(objectKey, request.getMimeType());

        return new CreateMediaUploadResponse(mediaAsset.getId(), presignedURL, objectKey, mediaAssetType,Instant.now().plus(20, ChronoUnit.MINUTES) );
    }

    @Override
    @Transactional
    public MediaAssetResponse confirmUpdate(UUID mediaId, UserPrincipal user) {
        MediaAsset mediaAsset = mediaAssetRepository.findById(mediaId).orElseThrow(
                () -> new NotFoundException("MediaAsset", "mediaId", mediaId)
        );

        if(!mediaAsset.getUploadedBy().getId().equals(user.getId())){
            throw new UnauthorizedException("Bạn không có quyền xác nhận file này");
        }

        if(MediaStatus.READY.equals(mediaAsset.getStatus())){
            log.info("Media {} đã được xác nhận trước đó.", mediaId);
            return mediaAssetMapper.toResponse(mediaAsset);
        }

        if(!MediaStatus.PENDING_UPLOAD.equals(mediaAsset.getStatus())){
            throw new BadRequestException("Media không ở trạng thái chờ upload (status: " + mediaAsset.getStatus() + ")");
        }

        // check thời hạn PresignURL
        if(mediaAsset.getExpiresAt() != null && Instant.now().isAfter(mediaAsset.getExpiresAt())){
            mediaAsset.setStatus(MediaStatus.FAILED);
            mediaAsset.setErrorMessage("Upload URL quá hạn trước khi được xác nhận ");
            mediaAssetRepository.save(mediaAsset);
            throw new BadRequestException("Phiên upload file đã hết hạn, vui lòng tạo link mới");
        }

        StatObjectResponse statObjectResponse = objectStorage.exists(mediaAsset.getObjectKey());

        if(statObjectResponse == null ){
            throw new BadRequestException("Tệp tin chưa được tải lên hệ thống lưu trữ (MinIO)");
        }

        Long size = Long.valueOf(statObjectResponse.size());

        if(size > MAX_IMAGE_SIZE){
            throw new InputValidationException("File Size", "Kích thước tệp tin khong được quá 50MB");
        }

        mediaAsset.setFileSize(size);
        mediaAsset.setConfirmedAt(Instant.now());
        mediaAsset.setStatus(MediaStatus.READY);

        return mediaAssetMapper.toResponse(mediaAsset);
    }

    private MediaAssetType determineAssetType(String mimeType) {

        return mimeType.startsWith("image") ? MediaAssetType.IMAGE : MediaAssetType.VIDEO;

    }

    public MediaAsset createMedia(CreateMediaUploadRequest request, User user, UUID mediaId, String objectKey) {
        MediaAsset mediaAsset = MediaAsset.builder()
                .id(mediaId)
                .uploadedBy(user)
                .originalName(request.getFilename())
                .mediaType(determineAssetType(request.getMimeType()))
                .mimeType(request.getMimeType())
                .objectKey(objectKey)
                .fileSize(request.getFileSize())
                .status(MediaStatus.PENDING_UPLOAD)
                .expiresAt(Instant.now().plus(20, ChronoUnit.MINUTES))
                .build();

        return mediaAssetRepository.save(mediaAsset);
    }

    public MediaAsset createMedia(CreateMediaUploadRequest request, User user) {
        UUID mediaId = UUID.randomUUID();
        String objectKey = "media/" + user.getId() + "/" + mediaId + "/source";
        return createMedia(request, user, mediaId, objectKey);
    }
}
