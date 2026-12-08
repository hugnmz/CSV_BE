package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.request.CreateConversationRequest;
import com.chosinhvien.backend.messaging.dto.request.MarkReadRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatCapabilitiesResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.dto.response.ConversationResponse;
import java.util.List;
import java.util.UUID;

/**
 * Facade nghiệp vụ chat cho controller REST/STOMP. Service chuyên trách xử lý ghi tin,
 * receipt, truy vấn và hội thoại; facade không tự chứa SQL hoặc chi tiết transport lưu trữ.
 */
public interface ChatService {
    ChatCapabilitiesResponse capabilities();

    ChatMessageResponse sendMessage(UserPrincipal principal, ChatMessageSendRequest request);

    CursorPageResponse<ChatMessageResponse> getConversationMessages(
            UserPrincipal principal, UUID conversationId, Long cursor, int limit);

    ConversationResponse getOrCreateConversation(UserPrincipal principal, CreateConversationRequest request);

    List<ConversationResponse> getUserConversations(UserPrincipal principal);

    void markAsRead(UserPrincipal principal, MarkReadRequest request);
}
