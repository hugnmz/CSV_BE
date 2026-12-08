package com.chosinhvien.backend.messaging.dto.response;

import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import java.util.UUID;

/** Metadata only; quarantine keys and scanner details never leave the backend. */
public record ChatAttachmentResponse(UUID id, UUID conversationId, UUID ownerId,
        String filename, long sizeBytes, String sha256, String contentType, ChatAttachmentState state) {
    public static ChatAttachmentResponse from(ChatAttachment attachment) {
        return new ChatAttachmentResponse(attachment.getId(), attachment.getConversationId(), attachment.getOwnerId(),
                attachment.getFilename(), attachment.getSizeBytes(), attachment.getSha256(),
                attachment.getContentType(), attachment.getState());
    }
}
