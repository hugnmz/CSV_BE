package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.service.ChatUploadBridge;
import com.chosinhvien.backend.media.service.UploadAuthorization;
import com.chosinhvien.backend.media.service.UploadCancellationService;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Triển khai ghi ý định hủy phiên hoặc media chưa binding trong DB (không rollback vì lỗi MinIO).
 */
@Service
@RequiredArgsConstructor
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class UploadCancellationServiceImpl implements UploadCancellationService {

    private final UploadAuthorization authorization;
    private final MediaUploadRepository uploads;
    private final MediaObjectRepository objects;
    private final MessageRepository messages;
    private final ChatUploadBridge chat;

    @Transactional(timeout = 10)
    @Override
    public void cancelSession(UUID ownerId, UUID sessionId) {
        UploadSession session = authorization.session(ownerId, sessionId, true);
        session.setClosed(true);
        // Khóa và hủy từng media chưa binding trong phiên theo đúng thứ tự SESSION -> UPLOAD
        for (MediaUpload ref : uploads.findBySessionIdOrderById(sessionId)) {
            cancelLocked(uploads.lock(ref.getId()).orElseThrow());
        }
    }

    @Transactional(timeout = 10)
    @Override
    public void cancel(UUID ownerId, UUID uploadId) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, true);
        if (isBound(upload)) {
            throw MediaException.conflict("MEDIA_ALREADY_BOUND");
        }
        cancelLocked(upload);
    }

    private boolean isBound(MediaUpload upload) {
        return upload.getListingId() != null
                || upload.getMessageId() != null
                || (upload.getChatAttachmentId() != null
                        && messages.existsByAttachmentId(upload.getChatAttachmentId()));
    }

    private void cancelLocked(MediaUpload upload) {
        if (isBound(upload)) {
            return;
        }
        upload.setStatus(UploadStatus.CANCELLED);
        chat.unavailable(upload, true);

        // Đánh dấu xóa toàn bộ object liên quan trong sổ cái để cleanup worker dọn bất đồng bộ
        Instant now = Instant.now();
        for (MediaObject object : objects.findByUploadIdOrderById(upload.getId())) {
            object.setRetained(false);
            object.setDeleteRequested(true);
            object.setDeleteAfter(now);
        }
    }
}
