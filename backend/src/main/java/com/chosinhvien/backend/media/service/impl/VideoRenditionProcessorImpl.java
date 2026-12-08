package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.MediaRenditionProcessor;
import com.chosinhvien.backend.media.service.MediaSnapshotService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Bộ xử lý video tuân thủ Open/Closed Principle (triển khai MediaRenditionProcessor cho UploadKind.VIDEO):
 * - Dùng FFprobe kiểm tra thời lượng (<= 10 phút) và độ phân giải đầu vào (<= 4K).
 * - Dùng FFmpeg xuất MP4 H.264/AAC, tối đa 1080p không upscale, faststart, bỏ metadata và sinh thumbnail.
 */
@Component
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
        // Bước 1: Dùng ffprobe kiểm tra cấu trúc, thời lượng và độ phân giải đầu vào
        VideoMeta meta = probe(snapshot);
        if (meta.durationMs() <= 0 || meta.durationMs() > properties.getVideoSeconds() * 1000L) {
            throw MediaException.rejected("VIDEO_DURATION_EXCEEDED");
        }
        if (meta.width() <= 0 || meta.height() <= 0
                || meta.width() > MAX_INPUT_WIDTH || meta.height() > MAX_INPUT_HEIGHT) {
            throw MediaException.rejected("VIDEO_RESOLUTION_EXCEEDED");
        }

        // Bước 2: Chuyển mã sang MP4 H.264/AAC, giới hạn tối đa 2 thread FFmpeg, không upscale quá 1080p
        Path displayPath = workDir.resolve("display.mp4");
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

        // Giám sát kích thước output để không làm đầy volume đĩa tạm
        long displaySize = Files.size(displayPath);
        if (displaySize <= 0 || displaySize > properties.getMaxOutputBytes()) {
            throw MediaException.rejected("VIDEO_OUTPUT_TOO_LARGE");
        }

        // Bước 3: Trích xuất thumbnail JPEG (cạnh dài tối đa 400px) từ khung hình đầu video
        Path thumbPath = workDir.resolve("thumbnail.jpg");
        runCommand(
                List.of(
                        properties.getFfmpeg(),
                        "-y",
                        "-ss", "00:00:00.5",
                        "-i", displayPath.toString(),
                        "-frames:v", "1",
                        "-vf", "scale='min(400,iw)':'min(400,ih)':force_original_aspect_ratio=decrease",
                        thumbPath.toString()),
                30_000L);

        // Đọc lại kích thước thành phẩm sau khi scale
        VideoMeta outMeta = probe(displayPath);
        return List.of(
                new RenderedArtifact(
                        ObjectRole.DISPLAY,
                        displayPath,
                        "video/mp4",
                        displaySize,
                        snapshotService.computeSha256(displayPath),
                        outMeta.width(),
                        outMeta.height(),
                        outMeta.durationMs()),
                new RenderedArtifact(
                        ObjectRole.THUMBNAIL,
                        thumbPath,
                        "image/jpeg",
                        Files.size(thumbPath),
                        snapshotService.computeSha256(thumbPath),
                        null,
                        null,
                        null));
    }

    private VideoMeta probe(Path file) throws IOException, InterruptedException {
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
        for (JsonNode stream : root.path("streams")) {
            if ("video".equals(stream.path("codec_type").asText())) {
                width = stream.path("width").asInt(0);
                height = stream.path("height").asInt(0);
                break;
            }
        }
        return new VideoMeta(width, height, Math.round(durationSec * 1000.0));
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
                throw new IOException("Tiến trình media vượt quá thời gian cho phép");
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

    private record VideoMeta(int width, int height, long durationMs) {}
}
