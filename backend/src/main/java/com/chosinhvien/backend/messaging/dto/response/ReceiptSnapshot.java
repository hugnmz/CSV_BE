package com.chosinhvien.backend.messaging.dto.response;

import java.time.Instant;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * Trạng thái receipt hiệu lực sau cập nhật. readSequence là mốc đọc dùng chung
 * cho account trong hội thoại; không phải sequence của riêng event thông báo.
 */
public record ReceiptSnapshot(UUID messageId, UUID conversationId, UUID recipientId,
                              @JsonFormat(shape = JsonFormat.Shape.STRING) Instant receivedAt,
                              @JsonFormat(shape = JsonFormat.Shape.STRING) Instant readAt, long readSequence) {}
