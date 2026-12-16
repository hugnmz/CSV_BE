package com.chosinhvien.backend.messaging.service;

import com.chosinhvien.backend.media.dto.response.PresignedDownloadUrlResponse;
import com.chosinhvien.backend.messaging.dto.request.ChatAttachmentCreateRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatAttachmentResponse;
import java.util.UUID;

public interface ChatAttachmentService {

    ChatAttachmentResponse create(UUID account, UUID conversation, ChatAttachmentCreateRequest request);

    ChatAttachmentResponse get(UUID account, UUID id);

    ChatAttachmentResponse cancel(UUID account, UUID id);

    PresignedDownloadUrlResponse presignUrl(UUID account, UUID id, boolean forceDownload);
}
