package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import java.util.List;
import java.util.UUID;

public interface MessageQueryService {
    ChatMessageResponse byId(UUID messageId);
    List<ChatMessageResponse> page(UUID accountId, UUID conversationId, long cursor, int limit, boolean forward);
}
