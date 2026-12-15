package com.chosinhvien.backend.media.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

/**
 * Kiểm tra magic bytes ảnh trực tiếp trên RAM (12 byte đầu) trước khi tải tiếp hoặc giải mã.
 */
public interface ImageMagicByteDetector {

    /** Nhận diện MIME thực từ mảng byte header (tối thiểu 3–12 byte); ném MediaException.rejected nếu không hợp lệ. */
    String detectHeader(byte[] header, int length);

    /**
     * Đọc 12 byte đầu trên RAM để xác thực magic bytes & policy, ngắt stream ngay nếu giả mạo;
     * chỉ ghi phần còn lại ra file tạm (tối đa declaredSize byte) khi hợp lệ.
     */
    String streamVerifiedToFile(InputStream source, String declaredMime, long declaredSize, Path destination)
            throws IOException;
}
