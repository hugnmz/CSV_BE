package com.chosinhvien.backend.media.service;

import java.util.UUID;

/**
 * Hợp đồng ghi ý định hủy phiên upload hoặc từng media chưa binding (không rollback vì lỗi MinIO).
 */
public interface UploadCancellationService {

    // Đóng phiên và đánh dấu hủy toàn bộ media chưa binding trong phiên
    void cancelSession(UUID ownerId, UUID sessionId);

    // Đánh dấu hủy 1 media chưa binding (ném 409 nếu đã gắn vào bài đăng hoặc tin nhắn)
    void cancel(UUID ownerId, UUID uploadId);
}
