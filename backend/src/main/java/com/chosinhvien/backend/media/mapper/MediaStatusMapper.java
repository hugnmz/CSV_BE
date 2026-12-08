package com.chosinhvien.backend.media.mapper;


import com.chosinhvien.backend.media.dto.response.MediaUploadStatusResponse;
import com.chosinhvien.backend.media.entity.MediaUpload;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Mapper DTO tách riêng để không lộ sourceKey, multipartId, signed URL hoặc thông tin scanner. */
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
@Component
public class MediaStatusMapper {
    public MediaUploadStatusResponse response(MediaUpload u) {
        return new MediaUploadStatusResponse(
                u.getId(),
                u.getStatus(),
                u.getKind(),
                u.getMediaAssetId(),
                u.getChatAttachmentId(),
                u.getFilename(),
                u.getSourceSize(),
                u.getErrorCode());
    }
}