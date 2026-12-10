package com.chosinhvien.backend.media.model;

import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import java.util.UUID;

public record PublishedObject(
        UUID objectId,
        ObjectRole role,
        String bucket,
        String key,
        RenderedArtifact artifact
) {
}
