package com.chosinhvien.backend.messaging.repository;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Custom Spring Data JPA repository fragment cho thao tác batch cập nhật updated_at
 * của nhiều cuộc hội thoại trong cùng 1 transaction micro-batch.
 */
public interface ConversationBatchRepository {

    void batchAdvanceUpdatedAt(Map<UUID, Instant> conversationTimestamps);
}
