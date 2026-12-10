package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.dto.request.CreateConversationRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatCapabilitiesResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.dto.response.ConversationResponse;
import java.util.List;
import java.util.UUID;

public interface ChatService {
    ChatCapabilitiesResponse capabilities();

    CursorPageResponse<ChatMessageResponse> getConversationMessages(
            UserPrincipal principal,
            UUID conversationId,
            Long cursor,
            int limit
    );

    ConversationResponse getOrCreateConversation(
            UserPrincipal principal,
            CreateConversationRequest request
    );

    List<ConversationResponse> getUserConversations(UserPrincipal principal);
}
