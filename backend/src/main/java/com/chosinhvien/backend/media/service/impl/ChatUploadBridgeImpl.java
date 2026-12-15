package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.dto.request.InitMediaUploadRequest;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.ChatUploadBridge;
import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import com.chosinhvien.backend.messaging.repository.ChatAttachmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Triển khai cầu nối giữa MediaUpload và ChatAttachment trong cùng transaction của người gọi.
 */
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
@Service
@RequiredArgsConstructor
public class ChatUploadBridgeImpl implements ChatUploadBridge {

    private final ChatAttachmentRepository attachments;

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public void reserve(MediaUpload mediaUpload, UploadSession uploadSession, InitMediaUploadRequest request) {
        if (uploadSession.getPurpose() != UploadPurpose.CHAT) {
            return;
        }
        if (request.chatAttachmentId() == null || attachments.existsById(request.chatAttachmentId())) {
            throw MediaException.conflict("ATTACHMENT_ID_ALREADY_USED");
        }

        attachments.save(
                ChatAttachment.builder()
                        .id(request.chatAttachmentId())
                        .conversationId(uploadSession.getConversationId())
                        .ownerId(mediaUpload.getOwnerId())
                        .filename(mediaUpload.getFilename())
                        .declaredType(mediaUpload.getDeclaredType())
                        .sizeBytes(mediaUpload.getSourceSize())
                        .sha256(mediaUpload.getSourceSha256())
                        .state(ChatAttachmentState.PENDING_UPLOAD)
                        .scanAttempts(0)
                        .nextAttemptAt(Instant.now())
                        .createdAt(Instant.now())
                        .expiresAt(uploadSession.getExpiresAt())
                        .build());
        mediaUpload.setChatAttachmentId(request.chatAttachmentId());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public void ready(MediaUpload upload, MediaObject primary, MediaObject thumbnail) {
        if (upload.getPurpose() != UploadPurpose.CHAT || upload.getChatAttachmentId() == null) {
            return;
        }
        ChatAttachment attachment = attachments.lock(upload.getChatAttachmentId()).orElseThrow();

        // Cập nhật tọa độ thành phẩm sau xử lý (WebP cho ảnh, MP4 +faststart + thumbnail.webp cho video, bản copy cho file)
        attachment.setObjectKey(primary.getObjectKey());
        attachment.setThumbnailObjectKey(thumbnail != null ? thumbnail.getObjectKey() : null);
        attachment.setObjectVersion(null);
        attachment.setContentType(primary.getMimeType());
        if (primary.getFileSize() != null && primary.getFileSize() > 0) {
            attachment.setSizeBytes(primary.getFileSize());
        }
        if (primary.getSha256() != null) {
            attachment.setSha256(primary.getSha256());
        }
        attachment.setCandidateKey(null);
        attachment.setState(ChatAttachmentState.AVAILABLE);
        attachment.setLeaseToken(null);
        attachment.setLeaseUntil(null);

        // Giữ reservation 24 giờ trước khi gắn vào tin nhắn; object trên S3 tự dọn theo tag status=temp nếu không bind
        attachment.setExpiresAt(Instant.now().plusSeconds(86400));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public void unavailable(MediaUpload upload, boolean cancelled) {
        if (upload.getChatAttachmentId() == null || upload.getMessageId() != null) {
            return;
        }
        ChatAttachment chatAttachment = attachments.lock(upload.getChatAttachmentId()).orElseThrow();
        chatAttachment.setState(cancelled ? ChatAttachmentState.CANCELLED : ChatAttachmentState.REJECTED);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public void markUnavailableBatch(List<UUID> chatAttachmentIds, boolean cancelled) {
        if (chatAttachmentIds == null || chatAttachmentIds.isEmpty()) {
            return;
        }
        ChatAttachmentState targetState = cancelled
                ? ChatAttachmentState.CANCELLED
                : ChatAttachmentState.REJECTED;
        attachments.updateStateByIds(chatAttachmentIds, targetState);
    }
}
