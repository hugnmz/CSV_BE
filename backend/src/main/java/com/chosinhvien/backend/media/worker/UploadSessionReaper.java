package com.chosinhvien.backend.media.worker;

import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.ChatUploadBridge;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Reaper chạy định kỳ để đóng các UploadSession đã quá hạn heartbeat (tab bị đóng đột ngột)
 * và đánh dấu EXPIRED + lên lịch xóa cho mọi upload chưa gắn vào bài đăng/tin nhắn.
 */
@Component
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class UploadSessionReaper {

    private final UploadSessionRepository sessionRepository;
    private final MediaUploadRepository uploadRepository;
    private final MediaObjectRepository objectRepository;
    private final MessageRepository messageRepository;
    private final ChatUploadBridge chatUploadBridge;
    private final Clock clock;

    public UploadSessionReaper(
            UploadSessionRepository sessionRepository,
            MediaUploadRepository uploadRepository,
            MediaObjectRepository objectRepository,
            MessageRepository messageRepository,
            ChatUploadBridge chatUploadBridge,
            @Qualifier("mediaClock") Clock clock) {
        this.sessionRepository = sessionRepository;
        this.uploadRepository = uploadRepository;
        this.objectRepository = objectRepository;
        this.messageRepository = messageRepository;
        this.chatUploadBridge = chatUploadBridge;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 60_000, scheduler = "mediaScheduler")
    @Transactional(timeout = 10)
    public void reapExpiredSessions() {
        Instant now = clock.instant();
        List<UploadSession> expired = sessionRepository.findFirst100ByClosedFalseAndExpiresAtBeforeOrderByExpiresAt(now);
        for (UploadSession ref : expired) {
            UploadSession session = sessionRepository.lock(ref.getId()).orElse(null);
            if (session == null || session.isClosed() || now.isBefore(session.getExpiresAt())) {
                continue;
            }
            session.setClosed(true);

            // Hết hạn toàn bộ media trong phiên chưa được gắn vào bài đăng hoặc tin nhắn
            for (MediaUpload uploadRef : uploadRepository.findBySessionIdOrderById(session.getId())) {
                MediaUpload upload = uploadRepository.lock(uploadRef.getId()).orElse(null);
                if (upload == null || isBound(upload)) {
                    continue;
                }
                if (upload.getStatus() == UploadStatus.PENDING_UPLOAD
                        || upload.getStatus() == UploadStatus.PROCESSING
                        || upload.getStatus() == UploadStatus.READY) {
                    upload.setStatus(UploadStatus.EXPIRED);
                    chatUploadBridge.unavailable(upload, true);
                    for (MediaObject obj : objectRepository.findByUploadIdOrderById(upload.getId())) {
                        obj.setRetained(false);
                        obj.setDeleteRequested(true);
                        obj.setDeleteAfter(now);
                    }
                }
            }
        }
    }

    private boolean isBound(MediaUpload upload) {
        return upload.getListingId() != null
                || upload.getMessageId() != null
                || upload.getAvatarUserId() != null
                || (upload.getChatAttachmentId() != null
                        && messageRepository.existsByAttachmentId(upload.getChatAttachmentId()));
    }
}
