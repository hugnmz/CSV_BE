package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.dto.response.ChatInboxResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatSyncResponse;
import java.util.List;
import java.util.UUID;

/**
 * Hợp đồng lấy tin bù, unread và snapshot receipt cho account đã đăng nhập.
 * Tách việc đồng bộ dữ liệu khỏi transport STOMP và vòng đời cửa sổ chat.
 */
public interface ChatSyncService {
    ChatSyncResponse catchUp(UUID accountId, UUID conversationId, long afterSequence);
    List<ChatInboxResponse> inbox(UUID accountId);
    List<ChatMessageResponse> snapshots(UUID accountId, List<UUID> messageIds);
}
