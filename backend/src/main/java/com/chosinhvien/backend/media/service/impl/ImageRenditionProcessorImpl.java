package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.MediaRenditionProcessor;
import com.chosinhvien.backend.media.service.MediaSnapshotService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;

/**
 * Bộ xử lý ảnh tuân thủ Open/Closed Principle (triển khai MediaRenditionProcessor cho UploadKind.IMAGE):
 * - Kiểm tra giới hạn pixel (<= 40 MP) TRƯỚC khi giải mã bitmap để chống pixel bomb.
 * - Re-encode sạch (loại bỏ EXIF và payload nối đuôi) và sinh thumbnail cạnh dài 400px.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
public class ImageRenditionProcessorImpl implements MediaRenditionProcessor {

    private static final int DISPLAY_MAX_EDGE = 1920;
    private static final int THUMBNAIL_MAX_EDGE = 400;

    private final MediaUploadProperties properties;
    private final MediaSnapshotService snapshotService;

    @Override
    public boolean supports(UploadKind kind) {
        return kind == UploadKind.IMAGE;
    }

    @Override
    public List<RenderedArtifact> process(Path snapshot, Path workDir) throws IOException {
        // Bước 1: Đọc kích thước ảnh từ header mà chưa cấp phát bitmap (chống pixel bomb)
        Dimension dimensions = readDimensionsSafely(snapshot);
        long pixels = (long) dimensions.width * dimensions.height;
        if (dimensions.width <= 0 || dimensions.height <= 0 || pixels > properties.getImagePixels()) {
            throw MediaException.rejected("IMAGE_PIXELS_EXCEEDED");
        }

        // Bước 2: Giải mã bitmap (hỗ trợ JPEG/PNG/WebP thông qua ImageIO SPI)
        BufferedImage source = ImageIO.read(snapshot.toFile());
        if (source == null) {
            throw MediaException.rejected("CORRUPT_IMAGE");
        }

        // Bước 3: Re-encode ảnh hiển thị sạch (tối đa 1920px, không upscale) và loại bỏ hoàn toàn EXIF
        BufferedImage displayImg = resizeKeepingAspect(source, DISPLAY_MAX_EDGE);
        Path displayPath = workDir.resolve("display.jpg");
        writeJpeg(displayImg, displayPath);

        // Bước 4: Sinh thumbnail cạnh dài tối đa 400px, không crop mất nội dung
        BufferedImage thumbImg = resizeKeepingAspect(displayImg, THUMBNAIL_MAX_EDGE);
        Path thumbPath = workDir.resolve("thumbnail.jpg");
        writeJpeg(thumbImg, thumbPath);

        return List.of(
                new RenderedArtifact(
                        ObjectRole.DISPLAY,
                        displayPath,
                        "image/jpeg",
                        Files.size(displayPath),
                        snapshotService.computeSha256(displayPath),
                        displayImg.getWidth(),
                        displayImg.getHeight(),
                        null),
                new RenderedArtifact(
                        ObjectRole.THUMBNAIL,
                        thumbPath,
                        "image/jpeg",
                        Files.size(thumbPath),
                        snapshotService.computeSha256(thumbPath),
                        thumbImg.getWidth(),
                        thumbImg.getHeight(),
                        null));
    }

    private Dimension readDimensionsSafely(Path file) throws IOException {
        try (ImageInputStream iis = ImageIO.createImageInputStream(file.toFile())) {
            if (iis == null) {
                throw MediaException.rejected("CORRUPT_IMAGE");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                throw MediaException.rejected("UNSUPPORTED_FILE_TYPE");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                return new Dimension(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        }
    }

    private BufferedImage resizeKeepingAspect(BufferedImage source, int maxEdge) {
        int w = source.getWidth();
        int h = source.getHeight();
        int longest = Math.max(w, h);
        int targetW = w;
        int targetH = h;
        if (longest > maxEdge) {
            double scale = (double) maxEdge / longest;
            targetW = Math.max(1, (int) Math.round(w * scale));
            targetH = Math.max(1, (int) Math.round(h * scale));
        }

        // Vẽ lại lên nền trắng RGB chuẩn để xử lý kênh alpha (PNG/WebP trong suốt) và bỏ EXIF
        BufferedImage output = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = output.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, targetW, targetH);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(source, 0, 0, targetW, targetH, null);
        } finally {
            g.dispose();
        }
        return output;
    }

    private void writeJpeg(BufferedImage image, Path target) throws IOException {
        if (!ImageIO.write(image, "jpg", target.toFile())) {
            throw new IOException("Không tìm thấy JPEG ImageIO writer");
        }
    }
}
