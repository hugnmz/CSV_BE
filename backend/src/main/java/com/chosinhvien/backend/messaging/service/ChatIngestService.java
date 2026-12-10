package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.dto.request.ChatMessageSendRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatIngestResponse;
import com.chosinhvien.backend.messaging.rabbit.ChatPersistEnvelope;
import java.util.List;

public interface ChatIngestService {
    ChatIngestResponse ingest(UserPrincipal principal, List<ChatMessageSendRequest> requests);
    void enqueueInternal(ChatPersistEnvelope envelope);
}
