package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.MediaMimeDetector;
import org.apache.tika.Tika;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/**
 * Nhận diện MIME thực bằng Apache Tika và kiểm tra giới hạn chống zip-bomb/archive mã hóa.
 */
@Component
@ConditionalOnProperty(name = "app.media.worker-enabled", havingValue = "true")
public class TikaMediaMimeDetector implements MediaMimeDetector {

    // Giới hạn an toàn cho tệp archive theo mục 3.1 đặc tả kỹ thuật
    private static final int MAX_ARCHIVE_ENTRIES = 1000;
    private static final long MAX_UNCOMPRESSED_BYTES = 100L * 1024 * 1024;
    private static final int MAX_ARCHIVE_DEPTH = 3;

    private final Tika tika = new Tika();

    @Override
    public String detect(Path file, String filename) throws IOException {
        // Ưu tiên phát hiện thuần từ magic bytes nội dung để chống giả mạo phần mở rộng
        String byContent = tika.detect(file);
        if ("application/zip".equals(byContent) && filename != null) {
            // Với tài liệu Office OOXML (docx/xlsx/pptx vốn là container ZIP), dùng thêm tên file để nhận diện chính xác
            String withName = tika.detect(file.toFile());
            if (withName != null && withName.startsWith("application/vnd.openxmlformats-officedocument.")) {
                return withName;
            }
        }
        return byContent;
    }

    @Override
    public void inspectArchiveIfNeeded(Path file, String detectedMime) throws IOException {
        if (!"application/zip".equals(detectedMime) && !"application/x-zip-compressed".equals(detectedMime)) {
            return;
        }
        try (InputStream in = Files.newInputStream(file)) {
            inspectZipStream(in, 1, new long[] {0L, 0L});
        } catch (ZipException ex) {
            // File ZIP hỏng hoặc có mật khẩu (encrypted) không thể kiểm dịch đầy đủ -> từ chối
            throw MediaException.rejected("ARCHIVE_UNSCANNABLE");
        }
    }

    // Duyệt đệ quy stream ZIP với bộ đếm dùng chung [entries, totalBytes] và giới hạn tối đa 3 tầng lồng nhau
    private void inspectZipStream(InputStream raw, int depth, long[] counters) throws IOException {
        if (depth > MAX_ARCHIVE_DEPTH) {
            throw MediaException.rejected("ARCHIVE_DEPTH_EXCEEDED");
        }
        ZipInputStream zis = new ZipInputStream(raw);
        byte[] buffer = new byte[8192];
        ZipEntry entry;
        while ((entry = zis.getNextEntry()) != null) {
            counters[0]++;
            if (counters[0] > MAX_ARCHIVE_ENTRIES) {
                throw MediaException.rejected("ARCHIVE_ENTRIES_EXCEEDED");
            }
            // Đọc byte thực tế để tính dung lượng giải nén thật (không tin entry.getSize() có thể bị làm giả)
            int read;
            while ((read = zis.read(buffer)) != -1) {
                counters[1] += read;
                if (counters[1] > MAX_UNCOMPRESSED_BYTES) {
                    throw MediaException.rejected("ARCHIVE_SIZE_EXCEEDED");
                }
            }
            zis.closeEntry();
        }
    }
}
