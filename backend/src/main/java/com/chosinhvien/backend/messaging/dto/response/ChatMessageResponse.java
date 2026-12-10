package com.chosinhvien.backend.messaging.dto.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import java.util.UUID;
import lombok.Builder;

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
        Integer protocolVersion,
        String persistence,
        String kind,
        String metadata,
        UUID attachmentId
) {
}
