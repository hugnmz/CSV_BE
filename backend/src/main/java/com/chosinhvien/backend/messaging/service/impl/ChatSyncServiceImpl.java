package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.common.ChatErrorCode;
import com.chosinhvien.backend.messaging.common.ChatMessageValidator;
import com.chosinhvien.backend.messaging.dto.response.ChatInboxResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatSyncResponse;
import com.chosinhvien.backend.messaging.exception.ChatCommandException;
import com.chosinhvien.backend.messaging.mapper.ChatMessageMapper;
import com.chosinhvien.backend.messaging.repository.ChatInboxRepository;
import com.chosinhvien.backend.messaging.service.ChatSyncService;
import com.chosinhvien.backend.messaging.service.MessageQueryService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatSyncServiceImpl implements ChatSyncService {
    private final ChatInboxRepository inboxRepository;
    private final MessageQueryService queryService;
    private final ChatMessageMapper messageMapper;

    @Override
    public ChatSyncResponse catchUp(UUID accountId, UUID conversationId, long afterSequence) {
        if (afterSequence < 0 || afterSequence > ChatMessageValidator.MAX_SAFE_SEQUENCE) {
            throw new ChatCommandException(ChatErrorCode.INVALID_CURSOR);
        }
        List<ChatMessageResponse> rows = queryService.page(accountId, conversationId, afterSequence, 101, true);
        List<ChatMessageResponse> page = rows.size() > 100 ? rows.subList(0, 100) : rows;
        return new ChatSyncResponse(page, page.isEmpty() ? afterSequence : page.getLast().sequenceNumber(), rows.size() > 100);
    }

    @Override
    public List<ChatInboxResponse> inbox(UUID accountId) {
        return inboxRepository.findByAccount(accountId).stream().map(messageMapper::toInboxResponse).toList();
    }
}
