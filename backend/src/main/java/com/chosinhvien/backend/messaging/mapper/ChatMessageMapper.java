package com.chosinhvien.backend.messaging.mapper;

import com.chosinhvien.backend.messaging.dto.response.ChatInboxResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.entity.Message;
import com.chosinhvien.backend.messaging.repository.projection.ChatInboxProjection;
import com.chosinhvien.backend.messaging.repository.projection.ChatMessageProjection;
import java.time.Instant;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ChatMessageMapper {
    @Mapping(target = "protocolVersion", constant = "1")
    @Mapping(target = "persistence", constant = "persisted")
    @Mapping(target = "readAt", expression = "java(effectiveReadAt(message))")
    @Mapping(target = "receiptStatus", expression = "java(receiptStatus(message))")
    ChatMessageResponse toResponse(ChatMessageProjection message);

    ChatInboxResponse toInboxResponse(ChatInboxProjection inbox);

    default Instant effectiveReadAt(ChatMessageProjection message) {
        // Ưu tiên thời điểm đọc cụ thể đầu tiên của message. Nếu chưa có, dùng watermark
        // của phía nhận để suy ra các tin trước mốc đó đã được đánh dấu đọc.
        if (message.readAt() != null) return message.readAt();
        return message.readSequence() != null && message.readSequence() >= message.sequenceNumber()
                ? message.watermarkAt() : null;
    }

    default String receiptStatus(ChatMessageProjection message) {
        if (effectiveReadAt(message) != null) return "READ";
        return message.receivedAt() != null ? "DELIVERED" : null;
    }

    /**
     * Lịch sử/echo của writer cũ không chứng minh thiết bị đã nhận hoặc transaction đã commit.
     * Vì vậy không tự điền persistence hay receiptStatus cho nhánh tương thích này.
     */
    default ChatMessageResponse toLegacyResponse(Message message) {
        return ChatMessageResponse.builder()
                .id(message.getId()).conversationId(message.getConversation().getId())
                .senderId(message.getSender().getId()).senderName(message.getSender().getFullName())
                .content(message.getContent()).sequenceNumber(message.getSequenceNumber())
                .createdAt(message.getCreatedAt()).build();
    }
}
