package com.chosinhvien.backend.media.dto.response;

import com.chosinhvien.backend.media.common.TransferMode;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Thông tin xác thực upload trực tiếp lên MinIO (POST Policy cho file <= 10 MiB hoặc Multipart cho file > 10 MiB).
 */
public record UploadCredentialsResponse(
        UUID uploadId,
        TransferMode mode,
        String url,
        String method,
        Map<String, String> formFields,
        long partSize,
        int maxPartCount,
        Instant expiresAt) {}
