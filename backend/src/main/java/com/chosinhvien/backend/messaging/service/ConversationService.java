package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.dto.request.CreateConversationRequest;
import com.chosinhvien.backend.messaging.dto.response.ConversationResponse;
import java.util.List;

/**
 * Hợp đồng quản lý hội thoại và danh sách inbox, tách khỏi nghiệp vụ ghi từng tin.
 */
public interface ConversationService {
    ConversationResponse getOrCreate(UserPrincipal principal, CreateConversationRequest request);
    List<ConversationResponse> list(UserPrincipal principal);
}
