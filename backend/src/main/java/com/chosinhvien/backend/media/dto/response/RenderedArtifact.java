package com.chosinhvien.backend.media.dto.response;

import com.chosinhvien.backend.media.common.ObjectRole;

import java.nio.file.Path;

/**
 * Mô tả một tệp thành phẩm cục bộ sinh ra bởi bộ xử lý ảnh/video trước khi đưa lên MinIO.
 */
public record RenderedArtifact(
        ObjectRole role,
        Path file,
        String mimeType,
        long fileSize,
        String sha256,
        Integer width,
        Integer height,
        Long durationMs) {}
