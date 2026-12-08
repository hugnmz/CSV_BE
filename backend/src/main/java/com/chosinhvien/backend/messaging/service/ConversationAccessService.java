package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.entity.Conversation;
import java.util.UUID;

/**
 * Hợp đồng kiểm tra thành viên hội thoại. Trường hợp lock=true phải được gọi trong
 * transaction ghi để giữ khóa đến khi nghiệp vụ commit hoặc rollback.
 */
public interface ConversationAccessService {
    Conversation requireMember(UUID accountId, UUID conversationId, boolean lock);
    UUID partner(UUID accountId, UUID conversationId, boolean lock);
}
