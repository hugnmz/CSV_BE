package com.chosinhvien.backend.media.dto.response;

import com.chosinhvien.backend.media.common.UploadStatus;

import java.util.UUID;

/** Sự kiện đẩy trạng thái xử lý video (READY/REJECTED/FAILED) qua STOMP /user/queue/media-status. */
public record MediaStatusEvent(
        UUID uploadId,
        UploadStatus status,
        UUID mediaAssetId,
        UUID chatAttachmentId,
        String errorCode) {}
