package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.dto.response.RenderedArtifact;
import com.chosinhvien.backend.media.entity.MediaUpload;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Hợp đồng quản lý transaction ngắn cho vòng đời MediaJob (claim, heartbeat lease, sổ cái candidate, commit/retry/fail).
 */
public interface MediaJobLeaseService {

    record ClaimedJob(UUID jobId, UUID leaseToken, MediaUpload upload) {}

    record PublishedObject(UUID objectId, ObjectRole role, String bucket, String key, RenderedArtifact artifact) {}

    // Nhận (claim) job nguyên tử và cấp leaseToken mới
    Optional<ClaimedJob> claim(UUID jobId);

    // Gia hạn lease định kỳ; trả false nếu lease bị thu hồi hoặc upload đã bị hủy
    boolean renewLease(UUID jobId, UUID leaseToken);

    // Ghi trước bản ghi sổ cái MediaObject TRƯỚC khi upload thành phẩm lên MinIO
    UUID registerCandidate(
            UUID uploadId, String bucket, String key, ObjectRole role, UUID attemptToken, RenderedArtifact artifact);

    // Commit thành phẩm nguyên tử sang READY và lên lịch xóa tệp nguồn ở quarantine
    boolean commitReady(UUID jobId, UUID leaseToken, List<PublishedObject> published);

    // Lên lịch retry khi gặp lỗi hạ tầng tạm thời (hết số lần thử sẽ chuyển FAILED)
    void scheduleRetry(UUID jobId, UUID leaseToken, String errorCode);

    // Chấm dứt job vĩnh viễn do vi phạm chính sách/mã độc (REJECTED) hoặc hết lượt retry (FAILED)
    void failPermanent(UUID jobId, UUID leaseToken, String errorCode, boolean policyRejected);
}
