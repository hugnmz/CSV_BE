package com.chosinhvien.backend.messaging.dto.response;

import java.time.Instant;
import java.util.UUID;
import lombok.Builder;
import com.fasterxml.jackson.annotation.JsonFormat;

/**
 * Dữ liệu tin gửi về client. clientMessageId liên kết với tin chờ ở frontend; id là ID server,
 * sequenceNumber là thứ tự trong hội thoại. persistence=persisted chỉ dùng cho đường đã lưu
 * PostgreSQL; receivedAt/readAt phản ánh receipt thật, không suy ra từ việc phát STOMP.
 */
@Builder
public record ChatMessageResponse(
        UUID id,
        UUID conversationId,
        UUID senderId,
        String senderName,
        String content,
        Long sequenceNumber,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant createdAt,
        String clientMessageId,
        String receiptStatus,
        Integer protocolVersion,
        String persistence,
        String kind,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant receivedAt,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant readAt,
        UUID attachmentId
) {
}
