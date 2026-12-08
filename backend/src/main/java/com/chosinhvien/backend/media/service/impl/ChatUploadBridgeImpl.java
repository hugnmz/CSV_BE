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

/**
 * Triển khai cầu nối giữa MediaUpload và ChatAttachment trong cùng transaction của người gọi.
 */
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
@Service
@RequiredArgsConstructor
public class ChatUploadBridgeImpl implements ChatUploadBridge {

    private final ChatAttachmentRepository attachments;

    // Đặt chỗ ChatAttachment ngay khi khởi tạo upload cho mục đích CHAT (trước khi client đẩy byte lên MinIO)
    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public void reserve(MediaUpload mediaUpload, UploadSession uploadSession, InitMediaUploadRequest request) {
        if (uploadSession.getPurpose() != UploadPurpose.CHAT) {
            return;
        }
        if (request.chatAttachmentId() == null || attachments.existsById(request.chatAttachmentId())) {
            throw MediaException.conflict("ATTACHMENT_ID_ALREADY_USED");
        }

        // Tạo bản ghi đặt chỗ ChatAttachment và gắn ID vào MediaUpload để đối chiếu khi gửi tin nhắn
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

    // Chuyển ChatAttachment sang AVAILABLE sau khi worker kiểm dịch xong bản gốc và lưu vào bucket private
    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public void ready(MediaUpload upload, MediaObject original) {
        if (upload.getPurpose() != UploadPurpose.CHAT) {
            return;
        }
        ChatAttachment attachment = attachments.lock(upload.getChatAttachmentId()).orElseThrow();
        if (!attachment.getSha256().equals(original.getSha256())
                || attachment.getSizeBytes() != original.getFileSize()) {
            throw MediaException.conflict("FILE_IDENTITY_MISMATCH");
        }

        // Cập nhật tọa độ object đã kiểm dịch và mở khóa trạng thái AVAILABLE
        attachment.setObjectKey(original.getObjectKey());
        attachment.setObjectVersion(null);
        attachment.setContentType(original.getMimeType());
        attachment.setCandidateKey(null);
        attachment.setState(ChatAttachmentState.AVAILABLE);
        attachment.setLeaseToken(null);
        attachment.setLeaseUntil(null);

        // Giữ reservation 24 giờ trước khi gắn vào tin nhắn; file đã gắn tin nhắn không bị cron xóa
        attachment.setExpiresAt(Instant.now().plusSeconds(86400));
    }

    // Đánh dấu ChatAttachment không còn khả dụng khi user hủy hoặc file bị từ chối
    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public void unavailable(MediaUpload upload, boolean cancelled) {
        if (upload.getChatAttachmentId() == null || upload.getMessageId() != null) {
            return;
        }
        ChatAttachment chatAttachment = attachments.lock(upload.getChatAttachmentId()).orElseThrow();
        chatAttachment.setState(cancelled ? ChatAttachmentState.CANCELLED : ChatAttachmentState.REJECTED);
    }
}
