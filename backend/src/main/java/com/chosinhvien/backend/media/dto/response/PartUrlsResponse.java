package com.chosinhvien.backend.media.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Danh sách presigned PUT URL tương ứng với từng số thứ tự part được yêu cầu.
 */
public record PartUrlsResponse(
        UUID uploadId,
        Instant expiresAt,
        List<PartUrl> urls) {

    public record PartUrl(int partNumber, String url) {}
}
