package com.chosinhvien.backend.media.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PartUrlsResponse(
        UUID uploadId,
        Instant expiresAt,
        List<PartUrlResponse> urls
) {
}
