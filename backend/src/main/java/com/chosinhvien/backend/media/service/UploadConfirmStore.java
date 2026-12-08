package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.response.ObjectStat;
import com.chosinhvien.backend.media.entity.MediaUpload;

import java.time.Instant;
import java.util.UUID;

/**
 * Tầng lưu trữ transaction ngắn phục vụ cập nhật trạng thái upload (confirm, multipartId, hạn URL).
 * Tách riêng khỏi MediaUploadServiceImpl để không giữ transaction DB trong lúc gọi I/O MinIO.
 */
public interface UploadConfirmStore {

    // Lưu multipartId sau khi khởi tạo phiên multipart ngoài transaction
    MediaUpload saveMultipartId(UUID uploadId, String multipartId);

    // Cập nhật thời hạn URL ký mới nhất khi client renew credentials hoặc part URLs
    MediaUpload updateCredentialExpiry(UUID ownerId, UUID uploadId, Instant expiresAt);

    // Chuyển trạng thái sang PROCESSING, tạo MediaJob và MediaOutbox trong cùng 1 transaction PostgreSQL
    MediaUpload confirm(UUID ownerId, UUID uploadId, ObjectStat stat);
}
