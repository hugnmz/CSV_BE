package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;

/**
 * Hợp đồng gửi tin dùng chung cho REST và STOMP. Spring chọn một writer theo cấu hình:
 * writer PostgreSQL trả canonical đã lưu sau transaction; adapter Redis cũ chỉ xác nhận tiếp nhận.
 */
public interface MessagePersistenceService {
    ChatMessageResponse send(UserPrincipal principal, ChatMessageSendRequest request);
}
