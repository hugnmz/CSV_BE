package com.chosinhvien.backend.messaging.dto.response;

import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import java.util.UUID;

/** Metadata + Presigned GET URL ngắn hạn cho ảnh/video chat; không lộ objectKey nội bộ. */
public record ChatAttachmentResponse(
        UUID id,
        UUID conversationId,
        UUID ownerId,
        String filename,
        long sizeBytes,
        String sha256,
        String contentType,
        ChatAttachmentState state,
        String mediaUrl,
        String thumbnailUrl) {

    public static ChatAttachmentResponse from(ChatAttachment attachment) {
        return from(attachment, null, null);
    }

    public static ChatAttachmentResponse from(ChatAttachment attachment, String mediaUrl, String thumbnailUrl) {
        return new ChatAttachmentResponse(
                attachment.getId(),
                attachment.getConversationId(),
                attachment.getOwnerId(),
                attachment.getFilename(),
                attachment.getSizeBytes(),
                attachment.getSha256(),
                attachment.getContentType(),
                attachment.getState(),
                mediaUrl,
                thumbnailUrl);
    }
}
