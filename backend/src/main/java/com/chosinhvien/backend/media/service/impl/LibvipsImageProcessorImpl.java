package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.ImageFastPathProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Xử lý ảnh đồng bộ bằng libvips (vipsheader + vipsthumbnail) tuân thủ CDR 4 lớp:
 * - Bắt buộc bật VIPS_BLOCK_UNTRUSTED=1 để khóa mọi loader nguy hiểm (SVG/PDF/PS/ImageMagick).
 * - Kiểm tra kích thước (<= 40 MP, cạnh <= 16384px) trước khi giải mã bitmap.
 * - Tự xoay EXIF (--rotate) và loại bỏ toàn bộ metadata ([strip,Q=...]), xuất WebP sạch.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class LibvipsImageProcessorImpl implements ImageFastPathProcessor {

    private static final int DISPLAY_MAX_EDGE = 1920;
    private static final int THUMBNAIL_MAX_EDGE = 400;

    private final MediaUploadProperties properties;

    @Override
    public List<RenderedArtifact> process(Path sourceFile, Path workDir, UploadPurpose purpose)
            throws IOException, InterruptedException {
        long timeoutMs = Math.max(2_000L, properties.getImageProcessTimeout().toMillis());

        // Bước 1: Đọc kích thước từ header bằng vipsheader trước khi decode (chống Pixel Bomb)
        int[] dims = readDimensions(sourceFile, Math.min(5_000L, timeoutMs));
        int w = dims[0];
        int h = dims[1];
        long pixels = (long) w * h;
        int maxEdge = properties.getImageMaxEdgePx();
        if (w <= 0 || h <= 0 || w > maxEdge || h > maxEdge || pixels > properties.getImagePixels()) {
            throw MediaException.rejected("IMAGE_PIXELS_EXCEEDED");
        }

        // Bước 2: Re-encode ảnh hiển thị sạch sang WebP (<= 1920px, không upscale, autorot, strip EXIF)
        Path displayPath = workDir.resolve("display.webp");
        String displayOutSpec = displayPath.toAbsolutePath() + "[strip,Q=" + properties.getImageDisplayQuality() + "]";
        runVips(
                List.of(
                        properties.getVipsThumbnailBin(),
                        sourceFile.toAbsolutePath().toString(),
                        "--size", DISPLAY_MAX_EDGE + "x" + DISPLAY_MAX_EDGE + ">",
                        "--rotate",
                        "-o", displayOutSpec),
                timeoutMs);

        int[] displayDims = readDimensions(displayPath, 5_000L);
        List<RenderedArtifact> artifacts = new ArrayList<>(2);
        artifacts.add(new RenderedArtifact(
                ObjectRole.DISPLAY,
                displayPath,
                "image/webp",
                Files.size(displayPath),
                computeSha256(displayPath),
                displayDims[0],
                displayDims[1],
                null));

        // Bước 3: Với Listing/Avatar sinh thêm thumbnail WebP (<= 400px) từ display.webp cho cực nhanh
        if (purpose == UploadPurpose.LISTING) {
            Path thumbPath = workDir.resolve("thumbnail.webp");
            String thumbOutSpec = thumbPath.toAbsolutePath() + "[strip,Q=" + properties.getImageThumbnailQuality() + "]";
            runVips(
                    List.of(
                            properties.getVipsThumbnailBin(),
                            displayPath.toAbsolutePath().toString(),
                            "--size", THUMBNAIL_MAX_EDGE + "x" + THUMBNAIL_MAX_EDGE + ">",
                            "-o", thumbOutSpec),
                    timeoutMs);

            int[] thumbDims = readDimensions(thumbPath, 5_000L);
            artifacts.add(new RenderedArtifact(
                    ObjectRole.THUMBNAIL,
                    thumbPath,
                    "image/webp",
                    Files.size(thumbPath),
                    computeSha256(thumbPath),
                    thumbDims[0],
                    thumbDims[1],
                    null));
        }

        return artifacts;
    }

    private int[] readDimensions(Path file, long timeoutMs) throws IOException, InterruptedException {
        String widthStr = runVips(
                List.of(properties.getVipsHeaderBin(), "-f", "width", file.toAbsolutePath().toString()),
                timeoutMs).trim();
        String heightStr = runVips(
                List.of(properties.getVipsHeaderBin(), "-f", "height", file.toAbsolutePath().toString()),
                timeoutMs).trim();
        try {
            return new int[]{Integer.parseInt(widthStr), Integer.parseInt(heightStr)};
        } catch (NumberFormatException ex) {
            throw MediaException.rejected("CORRUPT_IMAGE");
        }
    }

    private String runVips(List<String> command, long timeoutMs) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(command);
        Map<String, String> env = pb.environment();
        // Khóa toàn bộ loader không tin cậy của libvips (chặn SVG/PDF/PS/ImageMagick) và giới hạn 1 thread/job
        env.put("VIPS_BLOCK_UNTRUSTED", "1");
        env.put("VIPS_CONCURRENCY", "1");
        pb.redirectErrorStream(false);

        Process process = pb.start();
        try {
            byte[] stdout = process.getInputStream().readAllBytes();
            boolean finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw MediaException.unavailable();
            }
            if (process.exitValue() != 0) {
                String stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
                log.debug("libvips trả mã lỗi {}: {}", process.exitValue(), stderr);
                throw MediaException.rejected("CORRUPT_IMAGE");
            }
            return new String(stdout, StandardCharsets.UTF_8);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private String computeSha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) {
                    digest.update(buf, 0, n);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Thiếu thuật toán SHA-256", ex);
        }
    }
}
