package com.chosinhvien.backend.messaging.service;

import java.util.UUID;

/**
 * Gửi signaling tới đúng một STOMP session thuộc đúng account.
 *
 * Đây không phải ACK thiết bị.
 * Kết quả ACCEPTED chỉ có nghĩa broker đã chấp nhận lần gửi.
 */
public interface ExactSessionSender {

    enum Result {
        ACCEPTED,
        TARGET_SESSION_GONE
    }

    Result send(
            UUID targetAccountId,
            String targetStompSessionId,
            Object payload
    );
}