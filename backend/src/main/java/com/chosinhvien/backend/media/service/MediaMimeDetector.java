package com.chosinhvien.backend.media.service;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Port nhận diện MIME thực tế và kiểm tra cấu trúc an toàn cho tệp nén (archive).
 */
public interface MediaMimeDetector {

    // Phát hiện MIME thực từ byte nội dung của snapshot (không tin đuôi file hay Content-Type từ client)
    String detect(Path file, String filename) throws IOException;

    // Kiểm tra giới hạn an toàn cho tệp ZIP/archive (tối đa 1000 entry, tổng giải nén <= 100 MiB, chặn mã hóa)
    void inspectArchiveIfNeeded(Path file, String detectedMime) throws IOException;
}
