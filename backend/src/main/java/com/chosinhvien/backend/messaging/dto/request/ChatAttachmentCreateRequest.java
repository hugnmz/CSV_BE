package com.chosinhvien.backend.messaging.dto.request;

import jakarta.validation.constraints.*;
import java.util.UUID;

public record ChatAttachmentCreateRequest(
        @NotNull UUID id,
        @NotBlank @Size(max = 255) String filename,
        @NotBlank @Size(max = 100) String contentType,
        @Min(0) @Max(104857600) long sizeBytes,
        @NotNull @Pattern(regexp = "[0-9a-f]{64}") String sha256
) { }
