package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.common.UploadKind;

/**
 * Hợp đồng kiểm tra chính sách tên tệp, phân loại media, giới hạn dung lượng và đối chiếu MIME thực tế.
 */
public interface MediaFilePolicy {

    // Chuẩn hóa tên tệp (NFC, bỏ path traversal & ký tự điều khiển) và chặn phần mở rộng thực thi/script
    String filename(String raw);

    // Suy ra nhóm loại tệp (IMAGE/VIDEO/FILE) từ MIME theo allowlist
    UploadKind kind(String mime);

    // Kiểm tra dung lượng theo đúng hạn mức từng nhóm loại (10 MiB ảnh / 100 MiB video / 20 MiB file)
    void validate(String mime, long size);

    // Đối chiếu MIME khai báo với MIME phát hiện thực tế từ byte stream để chặn giả mạo định dạng
    void actual(String declared, String detected, long size);
}
