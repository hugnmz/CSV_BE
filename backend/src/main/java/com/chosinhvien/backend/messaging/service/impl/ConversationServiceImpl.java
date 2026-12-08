package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.exception.BadRequestException;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.messaging.dto.request.CreateConversationRequest;
import com.chosinhvien.backend.messaging.dto.response.ConversationResponse;
import com.chosinhvien.backend.messaging.entity.Conversation;
import com.chosinhvien.backend.messaging.entity.Message;
import com.chosinhvien.backend.messaging.mapper.ConversationMapper;
import com.chosinhvien.backend.messaging.repository.ConversationRepository;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import com.chosinhvien.backend.messaging.service.ConversationService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

/**
 * Quản lý tạo/tái sử dụng hội thoại và danh sách inbox. Mapping response được tách
 * sang mapper; truy vấn tin cuối theo batch để tránh query riêng từng hội thoại.
 */
@Service
@RequiredArgsConstructor
public class ConversationServiceImpl implements ConversationService {
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final UserRepository userRepository;
    private final ConversationMapper conversationMapper;

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED, timeout = 10)
    public ConversationResponse getOrCreate(UserPrincipal principal, CreateConversationRequest request) {
        UUID accountId = principal.getId();
        UUID partnerId = request.partnerId();
        if (partnerId == null) {
            throw new BadRequestException("Thiếu người nhận tin nhắn");
        }
        if (accountId.equals(partnerId)) {
            throw new BadRequestException("Bạn không thể tự trò chuyện với chính mình");
        }
        // Tìm cùng cặp theo cả hai chiều; không tạo hội thoại mới theo nơi mở chat.
        Optional<Conversation> existing = conversationRepository.findByParticipants(accountId, partnerId);
        if (existing.isPresent()) {
            return toResponse(existing.get(), accountId);
        }
        if (!userRepository.existsById(partnerId)) {
            throw new NotFoundException("User", "id", partnerId);
        }
        // Không khóa một hàng hội thoại chưa tồn tại. Unique index + ON CONFLICT
        // bảo vệ cả trường hợp hai người/hai tab cùng mở chat lần đầu.
        conversationRepository.createIfAbsent(UUID.randomUUID(), accountId, partnerId);
        // READ_COMMITTED lấy snapshot mới sau khi INSERT đã chờ transaction cạnh tranh commit.
        Conversation conversation = conversationRepository.findByParticipants(accountId, partnerId)
                .orElseThrow(() -> new IllegalStateException("Conversation insert did not resolve a participant pair"));
        return toResponse(conversation, accountId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ConversationResponse> list(UserPrincipal principal) {
        List<Conversation> conversations = conversationRepository.findAllByUserId(principal.getId());
        if (conversations.isEmpty()) return List.of();
        // Lấy tin cuối của toàn bộ danh sách bằng một query thay vì query từng hội thoại.
        // Map theo conversationId giúp mapper tra cứu nhanh và không cần truy cập database.
        Map<UUID, Message> latestByConversation = messageRepository.findLatestMessages(
                        conversations.stream().map(Conversation::getId).toList()).stream()
                .collect(Collectors.toMap(message -> message.getConversation().getId(),
                        Function.identity()));
        return conversations.stream().map(conversation -> conversationMapper.toResponse(conversation, principal.getId(),
                Optional.ofNullable(latestByConversation.get(conversation.getId())))).toList();
    }

    private ConversationResponse toResponse(Conversation conversation, UUID accountId) {
        return conversationMapper.toResponse(conversation, accountId, messageRepository.findLatestMessage(conversation.getId()));
    }
}
