package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.MediaChatBindingService;
import com.chosinhvien.backend.media.service.MediaObjectTagSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Gắn media vào tin nhắn chat và xóa tag status=temp trên S3 sau khi commit. */
@org.springframework.boot.autoconfigure.condition.ConditionalOnExpression(
        "${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Service
@RequiredArgsConstructor
public class MediaChatBindingServiceImpl implements MediaChatBindingService {

    private final MediaUploadRepository mediaUploadRepository;
    private final UploadSessionRepository uploadSessionRepository;
    private final MediaObjectRepository mediaObjectRepository;
    private final MediaObjectTagSyncService tagSyncService;

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public UUID prepare(UUID owner, UUID conversation, UUID attachment) {
        MediaUpload mediaUpload = mediaUploadRepository.findByChatAttachmentId(attachment)
                .orElseThrow(() -> MediaException.conflict("MEDIA_NOT_MIGRATED"));

        UploadSession uploadSession = uploadSessionRepository.lock(mediaUpload.getSessionId()).orElseThrow();
        MediaUpload m = mediaUploadRepository.lock(mediaUpload.getId()).orElseThrow();

        if (m.getPurpose() != UploadPurpose.CHAT
                || !owner.equals(m.getOwnerId())
                || !conversation.equals(uploadSession.getConversationId())
                || uploadSession.isClosed()
                || !Instant.now().isBefore(uploadSession.getExpiresAt())
                || m.getStatus() != UploadStatus.READY
                || m.getMessageId() != null) {
            throw MediaException.conflict("MEDIA_NOT_READY_OR_ALREADY_BOUND");
        }
        return m.getId();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public void attach(UUID uploadId, UUID messageId) {
        MediaUpload m = mediaUploadRepository.lock(uploadId).orElseThrow();
        m.setMessageId(messageId);

        List<MediaObject> retained = mediaObjectRepository.findByUploadIdOrderById(uploadId).stream()
                .filter(MediaObject::isRetained)
                .toList();
        tagSyncService.clearTempTagsAfterCommit(retained);
    }
}
