package com.chosinhvien.backend.media.service;

import java.util.UUID;

/**
 * Port kích hoạt đẩy ngay bản ghi MediaOutbox sang RabbitMQ ngay sau khi transaction DB commit (afterCommit).
 */
public interface MediaOutboxDispatcher {

    void dispatchAsync(UUID outboxId);
}
