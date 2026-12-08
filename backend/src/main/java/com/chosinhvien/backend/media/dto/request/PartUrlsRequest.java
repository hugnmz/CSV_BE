package com.chosinhvien.backend.media.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Yêu cầu cấp URL ký (presigned PUT) theo lô cho các part trong phiên multipart upload.
 */
public record PartUrlsRequest(
        @NotEmpty
        @Size(max = 20)
        List<@Min(1) @Max(20) Integer> partNumbers) {}
