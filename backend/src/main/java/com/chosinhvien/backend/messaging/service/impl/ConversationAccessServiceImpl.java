package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.entity.Conversation;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import com.chosinhvien.backend.messaging.repository.ConversationRepository;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ConversationAccessServiceImpl implements ConversationAccessService {
    private final ConversationRepository conversationRepository;

    @Override
    public Conversation requireMember(UUID accountId, UUID conversationId, boolean lock) {
        // Dùng cùng lỗi quyền truy cập cho ID sai/không có quyền để không tiết lộ hội thoại.
        if (accountId == null || conversationId == null) throw new ChatCommandException(ChatErrorCode.FORBIDDEN);
        // Chỉ yêu cầu khóa ghi khi nghiệp vụ cần thay đổi dữ liệu.
        // Caller của nhánh lock=true phải đang ở trong transaction để khóa có hiệu lực đến commit.
        Conversation conversation = (lock ? conversationRepository.findByIdForUpdate(conversationId)
                : conversationRepository.findById(conversationId))
                .orElseThrow(() -> new ChatCommandException(ChatErrorCode.FORBIDDEN));
        // Chat hiện là 1–1: buyer hoặc seller mới được truy cập nội dung hội thoại.
        if (!accountId.equals(conversation.getBuyer().getId()) && !accountId.equals(conversation.getSeller().getId())) {
            throw new ChatCommandException(ChatErrorCode.FORBIDDEN);
        }
        return conversation;
    }

    @Override
    public UUID partner(UUID accountId, UUID conversationId, boolean lock) {
        Conversation conversation = requireMember(accountId, conversationId, lock);
        return accountId.equals(conversation.getBuyer().getId())
                ? conversation.getSeller().getId() : conversation.getBuyer().getId();
    }
}
