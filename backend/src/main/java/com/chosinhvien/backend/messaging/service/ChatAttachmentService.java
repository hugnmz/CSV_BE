package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.messaging.dto.request.ChatAttachmentCreateRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatAttachmentResponse;
import java.io.InputStream;
import java.util.UUID;

public interface ChatAttachmentService {
    record Download(ChatAttachmentResponse attachment, InputStream content) { }
    ChatAttachmentResponse create(UUID account, UUID conversation, ChatAttachmentCreateRequest request);
    ChatAttachmentResponse get(UUID account, UUID id);
    ChatAttachmentResponse upload(UUID account, UUID id, InputStream content);
    ChatAttachmentResponse cancel(UUID account, UUID id);
    Download download(UUID account, UUID id);
}
