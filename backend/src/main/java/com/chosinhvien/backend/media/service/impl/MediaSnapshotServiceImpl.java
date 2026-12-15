package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.MediaSnapshotService;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Tải bản chụp nguồn video vào đĩa tạm (tmpfs) và xác minh kích thước (kèm SHA-256 nếu client có gửi).
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
public class MediaSnapshotServiceImpl implements MediaSnapshotService {

    private final UploadObjectStorage storage;
    private final MediaUploadProperties properties;

    @Override
    public Path downloadVerified(MediaUpload upload, Path workDir) throws IOException {
        Path snapshot = workDir.resolve("source.bin");
        long maxAllowed = Math.max(upload.getSourceSize(), properties.getVideoBytes());
        boolean verifyHash = upload.getSourceSha256() != null && !upload.getSourceSha256().isBlank();
        MessageDigest digest = verifyHash ? sha256() : null;
        long total = 0L;

        try (InputStream in = storage.read(
                upload.getSourceBucket(), upload.getSourceKey(), upload.getSourceVersion());
             OutputStream out = Files.newOutputStream(snapshot)) {
            byte[] buffer = new byte[32 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > maxAllowed || total > upload.getSourceSize()) {
                    throw MediaException.rejected("SOURCE_CHANGED");
                }
                if (digest != null) {
                    digest.update(buffer, 0, read);
                }
                out.write(buffer, 0, read);
            }
        }

        if (total != upload.getSourceSize()) {
            throw MediaException.rejected("SOURCE_CHANGED");
        }
        if (digest != null) {
            String actualSha256 = HexFormat.of().formatHex(digest.digest());
            if (!actualSha256.equalsIgnoreCase(upload.getSourceSha256())) {
                throw MediaException.rejected("SOURCE_CHANGED");
            }
        }
        return snapshot;
    }

    @Override
    public String computeSha256(Path file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[16 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Thiếu thuật toán SHA-256", ex);
        }
    }
}
