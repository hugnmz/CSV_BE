package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.model.VideoMeta;
import com.chosinhvien.backend.media.service.MediaRenditionProcessor;
import com.chosinhvien.backend.media.service.MediaSnapshotService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Bộ xử lý VIDEO tối ưu:
 * - Smart Faststart Remux (-c copy -movflags +faststart) mất < 0.5s nếu đầu vào đã là H.264/AAC <= 1080p.
 * - Transcode fallback (libx264 veryfast + aac + faststart) khi codec lạ hoặc > 1080p.
 * - Xóa ngay file source trên tmpfs sau khi có display.mp4 để tiết kiệm RAM disk (256m), xuất thumbnail.webp.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
public class VideoRenditionProcessorImpl implements MediaRenditionProcessor {

    private static final int MAX_INPUT_WIDTH = 3840;
    private static final int MAX_INPUT_HEIGHT = 2160;

    private final MediaUploadProperties properties;
    private final MediaSnapshotService snapshotService;
    private final ObjectMapper objectMapper;

    @Override
    public boolean supports(UploadKind kind) {
        return kind == UploadKind.VIDEO;
    }

    @Override
    public List<RenderedArtifact> process(Path snapshot, Path workDir) throws IOException, InterruptedException {
        VideoMeta meta = probe(snapshot);
        if (meta.durationMs() <= 0 || meta.durationMs() > properties.getVideoSeconds() * 1000L) {
            throw MediaException.rejected("VIDEO_DURATION_EXCEEDED");
        }
        if (meta.width() <= 0 || meta.height() <= 0
                || meta.width() > MAX_INPUT_WIDTH || meta.height() > MAX_INPUT_HEIGHT) {
            throw MediaException.rejected("VIDEO_RESOLUTION_EXCEEDED");
        }

        Path displayPath = workDir.resolve("display.mp4");
        if (meta.canRemuxDirectly()) {
            log.debug("Smart Faststart Remux (-c copy) cho video {}x{} codec={}/{}",
                    meta.width(), meta.height(), meta.videoCodec(), meta.audioCodec());
            runCommand(
                    List.of(
                            properties.getFfmpeg(),
                            "-y",
                            "-i", snapshot.toString(),
                            "-c", "copy",
                            "-movflags", "+faststart",
                            "-map_metadata", "-1",
                            displayPath.toString()),
                    Math.min(60_000L, properties.getVideoTimeout().toMillis()));
        } else {
            log.debug("Transcode fallback (libx264) cho video {}x{} codec={}/{}",
                    meta.width(), meta.height(), meta.videoCodec(), meta.audioCodec());
            runCommand(
                    List.of(
                            properties.getFfmpeg(),
                            "-y",
                            "-i", snapshot.toString(),
                            "-threads", "2",
                            "-vf", "scale='min(1920,iw)':'min(1080,ih)':force_original_aspect_ratio=decrease:force_divisible_by=2",
                            "-c:v", "libx264",
                            "-preset", "veryfast",
                            "-crf", "24",
                            "-pix_fmt", "yuv420p",
                            "-c:a", "aac",
                            "-b:a", "128k",
                            "-movflags", "+faststart",
                            "-map_metadata", "-1",
                            displayPath.toString()),
                    properties.getVideoTimeout().toMillis());
        }

        // Xóa ngay bản nguồn trên tmpfs (256m) để tránh tràn RAM disk trước khi trích xuất thumbnail
        Files.deleteIfExists(snapshot);

        long displaySize = Files.size(displayPath);
        if (displaySize <= 0 || displaySize > properties.getMaxOutputBytes()) {
            throw MediaException.rejected("VIDEO_OUTPUT_TOO_LARGE");
        }

        // Trích xuất thumbnail WebP (cạnh dài tối đa 400px) nhẹ hơn JPEG
        Path thumbPath = workDir.resolve("thumbnail.webp");
        runCommand(
                List.of(
                        properties.getFfmpeg(),
                        "-y",
                        "-ss", "00:00:00.5",
                        "-i", displayPath.toString(),
                        "-frames:v", "1",
                        "-vf", "scale='min(400,iw)':'min(400,ih)':force_original_aspect_ratio=decrease",
                        "-c:v", "libwebp",
                        "-q:v", String.valueOf(properties.getImageThumbnailQuality()),
                        thumbPath.toString()),
                30_000L);

        VideoMeta outMeta = meta.canRemuxDirectly() ? meta : probe(displayPath);
        return List.of(
                new RenderedArtifact(
                        ObjectRole.DISPLAY,
                        displayPath,
                        "video/mp4",
                        displaySize,
                        null,
                        outMeta.width(),
                        outMeta.height(),
                        outMeta.durationMs()),
                new RenderedArtifact(
                        ObjectRole.THUMBNAIL,
                        thumbPath,
                        "image/webp",
                        Files.size(thumbPath),
                        snapshotService.computeSha256(thumbPath),
                        null,
                        null,
                        null));
    }

    VideoMeta probe(Path file) throws IOException, InterruptedException {
        String json = runCommand(
                List.of(
                        properties.getFfprobe(),
                        "-v", "error",
                        "-print_format", "json",
                        "-show_format",
                        "-show_streams",
                        file.toString()),
                30_000L);

        JsonNode root = objectMapper.readTree(json);
        double durationSec = root.path("format").path("duration").asDouble(0.0);
        int width = 0;
        int height = 0;
        String videoCodec = null;
        String audioCodec = null;
        for (JsonNode stream : root.path("streams")) {
            String codecType = stream.path("codec_type").asText();
            if ("video".equals(codecType) && videoCodec == null) {
                width = stream.path("width").asInt(0);
                height = stream.path("height").asInt(0);
                videoCodec = stream.path("codec_name").asText(null);
            } else if ("audio".equals(codecType) && audioCodec == null) {
                audioCodec = stream.path("codec_name").asText(null);
            }
        }
        return new VideoMeta(width, height, Math.round(durationSec * 1000.0), videoCodec, audioCodec);
    }

    private String runCommand(List<String> command, long timeoutMs) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(false);
        Process process = pb.start();
        try {
            byte[] stdout = process.getInputStream().readAllBytes();
            boolean finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IOException("Tiến trình FFmpeg vượt quá thời gian cho phép");
            }
            if (process.exitValue() != 0) {
                throw MediaException.rejected("UNSUPPORTED_VIDEO_CODEC");
            }
            return new String(stdout, StandardCharsets.UTF_8);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }
}
