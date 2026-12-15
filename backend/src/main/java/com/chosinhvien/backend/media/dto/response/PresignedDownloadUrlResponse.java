package com.chosinhvien.backend.media.dto.response;

import java.time.Instant;

/** Phản hồi cấp Presigned GET URL ngắn hạn cho trình duyệt tải trực tiếp từ S3/MinIO. */
public record PresignedDownloadUrlResponse(
        String url,
        String thumbnailUrl,
        String filename,
        String contentType,
        Instant expiresAt) {}
