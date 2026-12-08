package com.chosinhvien.backend.messaging.repository.projection;

import java.util.UUID;

/**
 * Kết quả đọc số tin chưa đọc và watermark của một account trong từng hội thoại.
 */
public record ChatInboxProjection(UUID conversationId, long unreadCount, long readSequence) {}
