package com.chosinhvien.backend.media.worker;

import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.ChatUploadBridge;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Đóng các UploadSession đã quá hạn heartbeat trong DB (không cần gọi xóa S3 vì object chưa bind
 * mang sẵn tag status=temp sẽ được S3 Lifecycle tự động xóa sau 24h).
 * Đã loại bỏ hoàn toàn N+1 query existsByAttachmentId trong vòng lặp.
 */
@Component
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
@Slf4j
public class UploadSessionReaper {

    private static final int BATCH_SIZE = 100;
    private static final int MAX_BATCHES_PER_RUN = 10;
    private static final Duration MAX_RUN_DURATION = Duration.ofSeconds(5);

    private final Clock clock;
    private final UploadSessionRepository sessionRepository;
    private final MediaUploadRepository uploadRepository;
    private final MediaObjectRepository objectRepository;
    private final ChatUploadBridge chatUploadBridge;
    private final TransactionTemplate transactionTemplate;
    private final MessageRepository messageRepository;

    public UploadSessionReaper(
            @Qualifier("mediaClock") Clock clock,
            UploadSessionRepository sessionRepository,
            MediaUploadRepository uploadRepository,
            MediaObjectRepository objectRepository,
            ChatUploadBridge chatUploadBridge,
            PlatformTransactionManager transactionManager,
            MessageRepository messageRepository) {
        this.clock = clock;
        this.sessionRepository = sessionRepository;
        this.uploadRepository = uploadRepository;
        this.objectRepository = objectRepository;
        this.chatUploadBridge = chatUploadBridge;
        this.messageRepository = messageRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setTimeout(3);
    }

    @Scheduled(fixedDelay = 300_000, scheduler = "mediaScheduler")
    public void reapExpiredSessions() {
        Instant now = clock.instant();
        Instant deadline = now.plus(MAX_RUN_DURATION);
        int totalReaped = 0;

        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            List<UUID> expiredIds = sessionRepository
                    .findFirst100IdsByClosedFalseAndExpiresAtBeforeOrderByExpiresAt(now);
            if (expiredIds.isEmpty()) {
                break;
            }

            for (UUID sessionId : expiredIds) {
                try {
                    boolean reaped = Boolean.TRUE.equals(
                            transactionTemplate.execute(status -> reapSingleSession(sessionId, now)));
                    if (reaped) {
                        totalReaped++;
                    }
                } catch (Exception ex) {
                    log.error("Failed to reap expired upload session {}", sessionId, ex);
                }
            }

            if (expiredIds.size() < BATCH_SIZE || clock.instant().isAfter(deadline)) {
                break;
            }
        }

        if (totalReaped > 0) {
            log.info("Reaped {} expired upload sessions", totalReaped);
        }
    }

    private boolean reapSingleSession(UUID sessionId, Instant now) {
        UploadSession session = sessionRepository.lock(sessionId).orElse(null);
        if (session == null || session.isClosed() || now.isBefore(session.getExpiresAt())) {
            return false;
        }
        session.setClosed(true);

        List<MediaUpload> uploads = uploadRepository.findAndLockBySessionIdOrderById(session.getId());
        if (uploads.isEmpty()) {
            return true;
        }

        // Batch query 1 lần duy nhất thay cho existsByAttachmentId trong vòng for (triệt tiêu N+1)
        List<UUID> candidateChatAttachments = uploads.stream()
                .filter(u -> u.getListingId() == null && u.getMessageId() == null && u.getAvatarUserId() == null)
                .map(MediaUpload::getChatAttachmentId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Set<UUID> boundChatAttachments = candidateChatAttachments.isEmpty()
                ? Set.of()
                : new HashSet<>(messageRepository.findBoundAttachmentIds(candidateChatAttachments));

        List<UUID> expiredUploadIds = new ArrayList<>();
        List<UUID> chatAttachmentIds = new ArrayList<>();

        for (MediaUpload upload : uploads) {
            if (isBound(upload, boundChatAttachments)) {
                continue;
            }
            if (upload.getStatus() == UploadStatus.PENDING_UPLOAD
                    || upload.getStatus() == UploadStatus.PROCESSING
                    || upload.getStatus() == UploadStatus.READY) {
                upload.setStatus(UploadStatus.EXPIRED);
                expiredUploadIds.add(upload.getId());

                if (upload.getChatAttachmentId() != null && upload.getMessageId() == null) {
                    chatAttachmentIds.add(upload.getChatAttachmentId());
                }
            }
        }

        if (!chatAttachmentIds.isEmpty()) {
            chatUploadBridge.markUnavailableBatch(chatAttachmentIds, true);
        }
        if (!expiredUploadIds.isEmpty()) {
            objectRepository.markDeleteRequestedByUploadIds(expiredUploadIds, now);
        }

        return true;
    }

    private boolean isBound(MediaUpload upload, Set<UUID> boundChatAttachments) {
        return upload.getListingId() != null
                || upload.getMessageId() != null
                || upload.getAvatarUserId() != null
                || (upload.getChatAttachmentId() != null
                && boundChatAttachments.contains(upload.getChatAttachmentId()));
    }
}
