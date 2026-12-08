package com.chosinhvien.backend.messaging.dto.response;

import java.util.UUID;

/**
 * Số unread và watermark do server tính cho một hội thoại của account hiện tại.
 */
public record ChatInboxResponse(UUID conversationId, long unreadCount, long readSequence) {}
