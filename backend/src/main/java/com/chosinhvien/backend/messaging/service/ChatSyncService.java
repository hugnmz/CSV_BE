package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.dto.response.ChatInboxResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatSyncResponse;
import java.util.List;
import java.util.UUID;

public interface ChatSyncService {
    ChatSyncResponse catchUp(UUID accountId, UUID conversationId, long afterSequence);
    List<ChatInboxResponse> inbox(UUID accountId);
}
