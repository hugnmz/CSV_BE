package com.chosinhvien.backend.messaging.dto.response;

import java.util.UUID;

/** Tín hiệu nhẹ báo client có tin nhắn mới đã commit DB để kéo /sync khi P2P không khả dụng. */
public record ChatSyncNudgeEvent(
        UUID conversationId,
        long latestSequence
) {
}
