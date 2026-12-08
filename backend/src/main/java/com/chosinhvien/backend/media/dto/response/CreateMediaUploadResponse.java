package com.chosinhvien.backend.media.dto.response;

import com.chosinhvien.backend.media.common.MediaAssetType;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateMediaUploadResponse {

    private UUID mediaId;
    private String uploadUrl;
    private String objectKey;
    private MediaAssetType mediaType;
    private Instant expiresAt;
}
