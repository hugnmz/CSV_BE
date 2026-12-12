package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.service.model.SequencedPersistRow;
import java.util.List;

/**
 * Custom Spring Data JPA repository fragment cho thao tác batch INSERT tin nhắn
 * có ON CONFLICT DO NOTHING (giữ tính idempotent cho RabbitMQ micro-batch).
 */
public interface MessageBatchRepository {

    void insertBatchIgnoreConflicts(List<SequencedPersistRow> rows);
}
