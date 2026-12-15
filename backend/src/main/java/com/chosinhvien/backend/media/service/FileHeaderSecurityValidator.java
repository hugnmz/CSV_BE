package com.chosinhvien.backend.media.service;

/**
 * Kiểm tra an toàn phần đầu file tổng quát (8 KB trên RAM) để chặn mã thực thi / script giả danh
 * mà không cần tải cả file 20 MiB về Backend.
 */
public interface FileHeaderSecurityValidator {

    /**
     * Xác thực 8 KB đầu tiên của tệp theo declaredMime và tên tệp;
     * ném MediaException.rejected nếu phát hiện chữ ký thực thi, script chủ động hoặc sai định dạng.
     */
    void validateHeader(byte[] header, String declaredMime, String filename);
}
