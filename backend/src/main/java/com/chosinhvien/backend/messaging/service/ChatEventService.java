package com.chosinhvien.backend.messaging.service;

import java.util.UUID;

/**
 * Ghi sự kiện cần phát vào outbox của transaction hiện tại. Lời gọi không tự gửi STOMP;
 * nghiệp vụ và sự kiện phải cùng commit để có thể phát lại sau crash.
 */
public interface ChatEventService {
    void enqueue(UUID recipientId, String destination, Object event);
}
