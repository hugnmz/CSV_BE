package com.chosinhvien.backend.media.model;

/** Thông tin kỹ thuật trích xuất từ ffprobe cho quyết định Smart Faststart Remux vs Transcode. */
public record VideoMeta(
        int width,
        int height,
        long durationMs,
        String videoCodec,
        String audioCodec) {

    public boolean canRemuxDirectly() {
        boolean h264 = "h264".equalsIgnoreCase(videoCodec);
        boolean fits1080p = width > 0 && height > 0 && width <= 1920 && height <= 1080;
        boolean aacOrSilent = audioCodec == null || audioCodec.isBlank() || "aac".equalsIgnoreCase(audioCodec);
        return h264 && fits1080p && aacOrSilent;
    }
}
