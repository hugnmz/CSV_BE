package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.PresignedDownloadUrlResponse;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import com.chosinhvien.backend.messaging.dto.request.ChatAttachmentCreateRequest;
import com.chosinhvien.backend.messaging.dto.response.ChatAttachmentResponse;
import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import com.chosinhvien.backend.messaging.service.ChatAttachmentService;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ChatAttachmentServiceImpl implements ChatAttachmentService {

    private final ChatAttachmentStateService states;
    private final UploadObjectStorage mediaStorage;
    private final MediaUploadProperties mediaProps;

    @Override
    public ChatAttachmentResponse create(UUID account, UUID conversation, ChatAttachmentCreateRequest request) {
        return ChatAttachmentResponse.from(states.create(account, conversation, request));
    }

    @Override
    public ChatAttachmentResponse get(UUID account, UUID id) {
        ChatAttachment attachment = states.view(account, id);
        return enrichWithPresignedUrls(attachment);
    }

    @Override
    public PresignedDownloadUrlResponse presignUrl(UUID account, UUID id, boolean forceDownload) {
        ChatAttachment attachment = states.view(account, id);
        if (attachment.getState() != ChatAttachmentState.AVAILABLE || attachment.getObjectKey() == null) {
            throw ChatAttachmentStateService.conflict();
        }
        Duration ttl = mediaProps.getPresignedGetTtl();
        String bucket = mediaProps.getPrivateBucket();
        String ct = attachment.getContentType();
        boolean inlineMedia = !forceDownload && isInlineMedia(ct);

        String url = inlineMedia
                ? mediaStorage.presignGetUrl(bucket, attachment.getObjectKey(), ttl, null, ct)
                : mediaStorage.presignGetUrl(bucket, attachment.getObjectKey(), ttl, attachment.getFilename(), "application/octet-stream");
        String thumbUrl = attachment.getThumbnailObjectKey() != null
                ? mediaStorage.presignGetUrl(bucket, attachment.getThumbnailObjectKey(), ttl, null, "image/webp")
                : null;
        return new PresignedDownloadUrlResponse(
                url,
                thumbUrl,
                attachment.getFilename(),
                inlineMedia ? ct : "application/octet-stream",
                Instant.now().plus(ttl));
    }

    private ChatAttachmentResponse enrichWithPresignedUrls(ChatAttachment attachment) {
        if (attachment.getState() != ChatAttachmentState.AVAILABLE || attachment.getObjectKey() == null) {
            return ChatAttachmentResponse.from(attachment);
        }
        String ct = attachment.getContentType();
        if (!isInlineMedia(ct)) {
            return ChatAttachmentResponse.from(attachment);
        }
        Duration ttl = mediaProps.getPresignedGetTtl();
        String bucket = mediaProps.getPrivateBucket();
        String mediaUrl = mediaStorage.presignGetUrl(bucket, attachment.getObjectKey(), ttl, null, ct);
        String thumbUrl = attachment.getThumbnailObjectKey() != null
                ? mediaStorage.presignGetUrl(bucket, attachment.getThumbnailObjectKey(), ttl, null, "image/webp")
                : null;
        return ChatAttachmentResponse.from(attachment, mediaUrl, thumbUrl);
    }

    private boolean isInlineMedia(String contentType) {
        return contentType != null && (contentType.startsWith("image/") || contentType.startsWith("video/"));
    }

    @Override
    public ChatAttachmentResponse cancel(UUID account, UUID id) {
        return ChatAttachmentResponse.from(states.cancel(account, id));
    }
}
