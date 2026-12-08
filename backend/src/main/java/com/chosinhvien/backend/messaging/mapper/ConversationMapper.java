package com.chosinhvien.backend.messaging.mapper;

import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.messaging.dto.response.ConversationResponse;
import com.chosinhvien.backend.messaging.entity.Conversation;
import com.chosinhvien.backend.messaging.entity.Message;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Chuyển hội thoại cùng tin cuối đã được service lấy sẵn sang response.
 * Mapper không gọi repository để tránh truy vấn ẩn khi map từng phần tử.
 */
@Component
public class ConversationMapper {
    public ConversationResponse toResponse(Conversation conv, UUID currentUserId, Optional<Message> latestMsg) {
        boolean isCurrentBuyer = conv.getBuyer().getId().equals(currentUserId);
        User partner = isCurrentBuyer ? conv.getSeller() : conv.getBuyer();
        return ConversationResponse.builder()
                .id(conv.getId())
                .partnerId(partner.getId())
                .partnerName(partner.getFullName())
                .lastMessage(latestMsg.map(Message::getContent).orElse("Chưa có tin nhắn nào"))
                .lastMessageAt(latestMsg.map(Message::getCreatedAt).orElse(conv.getCreatedAt()))
                .updatedAt(conv.getUpdatedAt())
                .build();
    }
}
