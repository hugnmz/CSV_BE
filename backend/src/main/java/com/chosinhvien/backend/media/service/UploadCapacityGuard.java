package com.chosinhvien.backend.media.service;

/**
 * Hợp đồng kiểm tra backpressure toàn pipeline trước khi cấp phiên upload mới.
 */
public interface UploadCapacityGuard {

    // Ném MediaException.unavailable() nếu backlog đang xử lý vượt ngưỡng hoặc outbox bị kẹt
    void requireCapacity();
}
