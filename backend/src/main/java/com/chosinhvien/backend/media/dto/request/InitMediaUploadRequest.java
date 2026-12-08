package com.chosinhvien.backend.media.dto.request;

import jakarta.validation.constraints.*;

import java.util.UUID;

public record InitMediaUploadRequest(
        @NotNull UUID sessionId,
        @NotNull UUID requestId,
        @NotBlank @Size(max = 255) String filename,
        @NotBlank @Size(max = 100) String mimeType,
        @Positive long fileSize,
        @NotNull @Pattern(regexp = "[0-9a-f]{64}") String sourceSha256,
        UUID chatAttachmentId) {}