package com.chosinhvien.backend.media.service;

/**
 * Hợp đồng chuyển đổi objectKey lưu trong DB sang URL public truy cập được từ trình duyệt/CDN.
 */
public interface MediaUrlResolver {

    // Sinh URL public đầy đủ cho objectKey (trả null nếu key trống)
    String resolveUrl(String objectKey);
}
