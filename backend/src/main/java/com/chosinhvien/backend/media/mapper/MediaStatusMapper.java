package com.chosinhvien.backend.media.mapper;

import com.chosinhvien.backend.media.dto.response.MediaUploadStatusResponse;
import com.chosinhvien.backend.media.dto.response.UploadCredentialsResponse;
import com.chosinhvien.backend.media.entity.MediaUpload;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Mapper DTO tách riêng để không lộ sourceKey, multipartId hoặc chi tiết nội bộ. */
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
@Component
public class MediaStatusMapper {

    public MediaUploadStatusResponse response(MediaUpload u) {
        return response(u, null);
    }

    public MediaUploadStatusResponse response(MediaUpload u, UploadCredentialsResponse credentials) {
        return new MediaUploadStatusResponse(
                u.getId(),
                u.getStatus(),
                u.getKind(),
                u.getMediaAssetId(),
                u.getChatAttachmentId(),
                u.getFilename(),
                u.getSourceSize(),
                u.getErrorCode(),
                credentials);
    }
}
