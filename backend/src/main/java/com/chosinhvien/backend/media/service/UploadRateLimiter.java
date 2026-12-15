package com.chosinhvien.backend.media.service;

import java.util.UUID;

/**
 * Giới hạn tốc độ khởi tạo upload nhẹ trên Redis, thay thế cho khóa bi quan dòng User trong DB.
 */
public interface UploadRateLimiter {

    /** Kiểm tra và ghi nhận thêm count lượt upload cho ownerId; ném UPLOAD_QUOTA_EXCEEDED nếu vượt ngưỡng. */
    void checkAndConsume(UUID ownerId, int count);
}
