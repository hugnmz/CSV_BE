package com.chosinhvien.backend.media.dto.response;

import com.chosinhvien.backend.media.common.MediaAssetType;
import com.chosinhvien.backend.media.common.MediaStatus;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MediaAssetResponse {

    private UUID id;
    private String url;
    private String thumbnailUrl;
    private MediaAssetType mediaType;
    private String mimeType;
    private Long fileSize;
    private Integer width;
    private Integer height;
    private Long durationMs;
    private MediaStatus status;
    private Integer sortOrder;
    private Instant createdAt;
}
