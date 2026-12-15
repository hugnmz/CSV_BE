package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.response.ObjectStat;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.model.PublishedObject;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Tầng lưu trữ transaction ngắn phục vụ cập nhật trạng thái upload (confirm, sync ready, multipartId, hạn URL).
 * Tách riêng khỏi MediaUploadServiceImpl để không giữ transaction DB trong lúc gọi I/O MinIO hoặc libvips.
 */
public interface UploadConfirmStore {

    // Lưu multipartId sau khi khởi tạo phiên multipart ngoài transaction
    MediaUpload saveMultipartId(UUID uploadId, String multipartId);

    // Cập nhật thời hạn URL ký mới nhất khi client renew credentials hoặc part URLs
    MediaUpload updateCredentialExpiry(UUID ownerId, UUID uploadId, Instant expiresAt);

    // Luồng bất đồng bộ (VIDEO): chuyển PROCESSING + tạo MediaJob + MediaOutbox (media.video)
    MediaUpload confirm(UUID ownerId, UUID uploadId, ObjectStat stat);

    // Luồng đồng bộ Fast-Path (IMAGE & FILE): ghi MediaObject + commit READY/AVAILABLE trong 1 transaction ngắn
    MediaUpload commitSyncReady(
            UUID ownerId, UUID uploadId, ObjectStat stat, UUID attemptToken, List<PublishedObject> published);

    // Đánh dấu REJECTED bền vững khi kiểm tra 12-byte/8KB/libvips phát hiện file vi phạm chính sách
    void markSyncRejected(UUID ownerId, UUID uploadId, String reason);
}
