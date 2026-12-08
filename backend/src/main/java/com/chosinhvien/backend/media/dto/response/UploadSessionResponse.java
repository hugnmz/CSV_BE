package com.chosinhvien.backend.media.dto.response;


import com.chosinhvien.backend.media.common.UploadPurpose;

import java.time.Instant;
import java.util.UUID;

public record UploadSessionResponse(UUID id, UploadPurpose purpose, Instant expiresAt) {}