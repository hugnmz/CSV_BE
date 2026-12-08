package com.chosinhvien.backend.messaging.dto.request;

import java.time.Instant;
import java.util.UUID;

/**
 * Lệnh nội bộ do adapter Redis tạo ra để import một message cũ; không phải request công khai.
 */
public record LegacyChatImportRequest(UUID messageId, UUID conversationId, UUID senderId,
                                     UUID recipientId, String content, long sequence, Instant createdAt) {}
