package com.chosinhvien.backend.media.dto.response;

import com.chosinhvien.backend.media.common.*;

import java.util.UUID;

public record MediaUploadStatusResponse(
        UUID uploadId,
        UploadStatus status,
        UploadKind mediaType,
        UUID mediaAssetId,
        UUID chatAttachmentId,
        String filename,
        long fileSize,
        String errorCode,
        UploadCredentialsResponse credentials) {

    public MediaUploadStatusResponse(
            UUID uploadId,
            UploadStatus status,
            UploadKind mediaType,
            UUID mediaAssetId,
            UUID chatAttachmentId,
            String filename,
            long fileSize,
            String errorCode) {
        this(uploadId, status, mediaType, mediaAssetId, chatAttachmentId, filename, fileSize, errorCode, null);
    }
}
