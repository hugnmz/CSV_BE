package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import com.chosinhvien.backend.messaging.mapper.ChatMessageMapper;
import com.chosinhvien.backend.messaging.repository.ChatMessageQueryRepository;
import com.chosinhvien.backend.messaging.repository.projection.ChatMessageProjection;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import com.chosinhvien.backend.messaging.service.MessageQueryService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MessageQueryServiceImpl implements MessageQueryService {
    private final ChatMessageQueryRepository messageQueryRepository;
    private final ConversationAccessService accessService;
    private final ChatMessageMapper messageMapper;

    @Override
    public ChatMessageResponse byId(UUID messageId) {
        return messageMapper.toResponse(messageQueryRepository.byId(messageId)
                .orElseThrow(() -> new ChatCommandException(ChatErrorCode.FORBIDDEN)));
    }

    @Override
    public List<ChatMessageResponse> page(UUID accountId, UUID conversationId, long cursor, int limit, boolean forward) {
        accessService.requireMember(accountId, conversationId, false);
        PageRequest page = PageRequest.of(0, Math.min(Math.max(limit, 1), 101));
        List<ChatMessageProjection> rows = forward
                ? messageQueryRepository.findAfter(conversationId, cursor, page)
                : messageQueryRepository.findBefore(conversationId, cursor, page);
        return rows.stream().map(messageMapper::toResponse).toList();
    }
}
