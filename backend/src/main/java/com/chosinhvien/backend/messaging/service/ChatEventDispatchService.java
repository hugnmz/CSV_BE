package com.chosinhvien.backend.messaging.service;

/**
 * Hợp đồng phát một batch outbox đã commit. Sự kiện có thể được gửi lại sau crash,
 * nên client phải chống trùng; phát thành công vào broker chưa phải receipt của thiết bị.
 */
public interface ChatEventDispatchService {
    void dispatchBatch();
}
