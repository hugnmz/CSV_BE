package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.model.VideoMeta;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VideoMetaAndRemuxDecisionTest {

    @Test
    void remuxesDirectlyWhenH264AacWithin1080p() {
        assertTrue(new VideoMeta(1920, 1080, 15_000, "h264", "aac").canRemuxDirectly());
        assertTrue(new VideoMeta(1280, 720, 10_000, "H264", null).canRemuxDirectly());
    }

    @Test
    void requiresTranscodeWhen4kOrNonH264OrNonAac() {
        assertFalse(new VideoMeta(3840, 2160, 15_000, "h264", "aac").canRemuxDirectly());
        assertFalse(new VideoMeta(1920, 1080, 15_000, "hevc", "aac").canRemuxDirectly());
        assertFalse(new VideoMeta(1920, 1080, 15_000, "vp9", "opus").canRemuxDirectly());
        assertFalse(new VideoMeta(1920, 1080, 15_000, "h264", "opus").canRemuxDirectly());
    }
}
