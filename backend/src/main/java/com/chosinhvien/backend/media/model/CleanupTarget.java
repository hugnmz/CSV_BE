package com.chosinhvien.backend.media.model;

import com.chosinhvien.backend.media.entity.MediaUpload;
import java.util.UUID;

public record CleanupTarget(
        UUID objectId,
        String bucket,
        String objectKey,
        MediaUpload sourceUpload
) {
}
