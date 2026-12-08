package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import java.util.List;
import java.util.UUID;

/**
 * Hợp đồng đọc message. page/snapshots nhận account để kiểm tra quyền; byId là thao tác
 * nội bộ cho nghiệp vụ đã xác thực quyền hoặc vừa ghi message trong transaction hiện tại.
 */
public interface MessageQueryService {
    ChatMessageResponse byId(UUID messageId);
    List<ChatMessageResponse> page(UUID accountId, UUID conversationId, long cursor, int limit, boolean forward);
    List<ChatMessageResponse> snapshots(UUID accountId, List<UUID> messageIds);
}
