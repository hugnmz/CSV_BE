package com.chosinhvien.backend.media.service.impl;
import com.chosinhvien.backend.media.common.*;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.*;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import java.time.Instant;
import java.util.UUID;
import com.chosinhvien.backend.media.service.MediaChatBindingService;

// bind find vào 1 tin nhắn cụ thể
/** Được gọi trước ChatAttachmentStateService.forMessage để giữ cùng thứ tự khóa với cancel. */
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression(
        "${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Service
@RequiredArgsConstructor
public class MediaChatBindingServiceImpl implements MediaChatBindingService {

    private  final MediaUploadRepository mediaUploadRepository;
    private final UploadSessionRepository uploadSessionRepository;

    // kiểm tra và giữ chỗ trước khi tạo tin nhắn
    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public UUID prepare(UUID owner, UUID conversation, UUID attachment) {

        MediaUpload mediaUpload = mediaUploadRepository.findByChatAttachmentId(attachment).orElseThrow(() -> MediaException.conflict("MEDIA_NOT_MIGRATED"));

        UploadSession uploadSession = uploadSessionRepository.lock(mediaUpload.getSessionId()).orElseThrow();

        MediaUpload m = mediaUploadRepository.lock(mediaUpload.getId()).orElseThrow();

        if (m.getPurpose() != UploadPurpose.CHAT
                || !owner.equals(m.getOwnerId())
                || !conversation.equals(uploadSession.getConversationId())
                || uploadSession.isClosed()
                || !Instant.now().isBefore(uploadSession.getExpiresAt())
                || m.getStatus() != UploadStatus.READY
                || m.getMessageId() != null)
            throw MediaException.conflict("MEDIA_NOT_READY_OR_ALREADY_BOUND");
        return m.getId();
    }

    // gắn file sau khi tin nhắn được lưu
    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public void attach(UUID uploadId, UUID messageId) {
        MediaUpload m = mediaUploadRepository.lock(uploadId).orElseThrow();
        m.setMessageId(messageId);
    }
}
