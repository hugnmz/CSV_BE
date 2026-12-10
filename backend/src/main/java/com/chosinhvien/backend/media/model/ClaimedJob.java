package com.chosinhvien.backend.media.model;

import com.chosinhvien.backend.media.entity.MediaUpload;
import java.util.UUID;

public record ClaimedJob(
        UUID jobId,
        UUID leaseToken,
        MediaUpload upload
) {
}
