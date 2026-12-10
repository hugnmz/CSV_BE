package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.common.http.CursorPageResponse;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.config.CallProperties;
import com.chosinhvien.backend.messaging.config.ChatAttachmentProperties;
import com.chosinhvien.backend.messaging.config.PeerProperties;
import com.chosinhvien.backend.messaging.dto.request.CreateConversationRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatCapabilitiesResponse;
import com.chosinhvien.backend.messaging.dto.response.ChatMessageResponse;
import com.chosinhvien.backend.messaging.dto.response.ConversationResponse;
import com.chosinhvien.backend.messaging.service.ChatService;
import com.chosinhvien.backend.messaging.service.ConversationService;
import com.chosinhvien.backend.messaging.service.MessageQueryService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements ChatService {
    private final MessageQueryService queryService;
    private final ConversationService conversationService;
    private final PeerProperties peerProperties;
    private final CallProperties callProperties;
    private final ChatAttachmentProperties attachmentProperties;

    @Override
    @Transactional(readOnly = true)
    public CursorPageResponse<ChatMessageResponse> getConversationMessages(
            UserPrincipal principal,
            UUID conversationId,
            Long cursor,
            int limit
    ) {
        int pageSize = limit > 0 && limit <= 100 ? limit : 30;
        List<ChatMessageResponse> rows = queryService.page(
                principal.getId(),
                conversationId,
                cursor == null ? Long.MAX_VALUE : cursor,
                pageSize + 1,
                false
        );
        boolean hasNext = rows.size() > pageSize;
        List<ChatMessageResponse> page = hasNext ? rows.subList(0, pageSize) : rows;
        return CursorPageResponse.<ChatMessageResponse>builder()
                .content(page)
                .hasNext(hasNext)
                .nextCursor(page.isEmpty() ? null : String.valueOf(page.getLast().sequenceNumber()))
                .pageSize(pageSize)
                .build();
    }

    @Override
    public ConversationResponse getOrCreateConversation(
            UserPrincipal principal,
            CreateConversationRequest request
    ) {
        return conversationService.getOrCreate(principal, request);
    }

    @Override
    public List<ConversationResponse> getUserConversations(UserPrincipal principal) {
        return conversationService.list(principal);
    }

    @Override
    public ChatCapabilitiesResponse capabilities() {
        return new ChatCapabilitiesResponse(
                1,
                true,
                peerProperties.isEnabled(),
                attachmentProperties.isEnabled(),
                peerProperties.isEnabled() && callProperties.isEnabled()
        );
    }
}
