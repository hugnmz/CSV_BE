package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.ImageMagicByteDetector;
import com.chosinhvien.backend.media.service.MediaFilePolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Nhận diện magic bytes JPEG/PNG/WebP thuần bằng 12 byte đầu trên RAM (không cần Apache Tika).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class ImageMagicByteDetectorImpl implements ImageMagicByteDetector {

    private static final int HEADER_BYTES = 12;
    private static final byte[] PNG_SIG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

    private final MediaFilePolicy filePolicy;

    @Override
    public String detectHeader(byte[] header, int length) {
        if (header == null || length < 3) {
            throw MediaException.rejected("CORRUPT_IMAGE");
        }
        // JPEG: FF D8 FF
        if ((header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (length >= PNG_SIG.length && startsWith(header, PNG_SIG)) {
            return "image/png";
        }
        // WebP: RIFF....WEBP
        if (length >= 12
                && "RIFF".equals(new String(header, 0, 4, StandardCharsets.US_ASCII))
                && "WEBP".equals(new String(header, 8, 4, StandardCharsets.US_ASCII))) {
            return "image/webp";
        }
        throw MediaException.rejected("UNSUPPORTED_FILE_TYPE");
    }

    @Override
    public String streamVerifiedToFile(InputStream source, String declaredMime, long declaredSize, Path destination)
            throws IOException {
        // Đọc đúng 12 byte đầu vào RAM trước khi tạo file tạm
        byte[] header = new byte[HEADER_BYTES];
        int headerRead = 0;
        while (headerRead < HEADER_BYTES) {
            int n = source.read(header, headerRead, HEADER_BYTES - headerRead);
            if (n == -1) {
                break;
            }
            headerRead += n;
        }

        String detectedMime = detectHeader(header, headerRead);
        filePolicy.actual(declaredMime, detectedMime, declaredSize);

        // Ghi header + phần còn lại có giới hạn chặt theo declaredSize (chống tráo dung lượng)
        long total = headerRead;
        if (total > declaredSize) {
            throw MediaException.rejected("SOURCE_CHANGED");
        }

        try (OutputStream out = Files.newOutputStream(destination)) {
            out.write(header, 0, headerRead);
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = source.read(buffer)) != -1) {
                total += read;
                if (total > declaredSize) {
                    throw MediaException.rejected("SOURCE_CHANGED");
                }
                out.write(buffer, 0, read);
            }
        }

        if (total != declaredSize) {
            throw MediaException.rejected("SOURCE_CHANGED");
        }
        return detectedMime;
    }

    private boolean startsWith(byte[] data, byte[] prefix) {
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
