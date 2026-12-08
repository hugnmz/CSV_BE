package com.chosinhvien.backend.media.service;

import com.chosinhvien.backend.media.dto.request.CompleteMultipartRequest;
import com.chosinhvien.backend.media.dto.request.PartUrlsRequest;
import com.chosinhvien.backend.media.dto.response.MultipartStatusResponse;
import com.chosinhvien.backend.media.dto.response.PartUrlsResponse;

import java.util.UUID;

/**
 * Dịch vụ quản lý luồng S3 Multipart Upload cho các tệp > 10 MiB (hỗ trợ resume part khi mất mạng).
 */
public interface MultipartUploadService {

    // Cấp danh sách presigned PUT URL theo lô cho các part được yêu cầu
    PartUrlsResponse partUrls(UUID ownerId, UUID uploadId, PartUrlsRequest request);

    // Đối soát danh sách part đã upload thành công trên MinIO trong phiên còn hạn
    MultipartStatusResponse parts(UUID ownerId, UUID uploadId);

    // Hoàn tất ghép các part thành tệp hoàn chỉnh trên quarantine (lũy đẳng)
    void complete(UUID ownerId, UUID uploadId, CompleteMultipartRequest request);

    // Hủy phiên multipart chưa binding và dọn part dở
    void abort(UUID ownerId, UUID uploadId);
}
