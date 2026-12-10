package com.chosinhvien.backend.media.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MultipartPartRequest(
        @Min(1) @Max(20) int partNumber,
        @NotBlank @Size(max = 200) String etag
) {
}
