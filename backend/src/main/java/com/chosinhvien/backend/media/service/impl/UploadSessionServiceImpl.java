package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.common.exception.ForbiddenException;
import com.chosinhvien.backend.media.common.UploadPurpose;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.UploadSessionResponse;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.UploadAuthorization;
import com.chosinhvien.backend.media.service.UploadCancellationService;
import com.chosinhvien.backend.media.service.UploadSessionService;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Triển khai quản lý phiên upload (SRP: chỉ quản lý lifecycle của UploadSession, không xử lý byte hay MinIO).
 */
@Service
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class UploadSessionServiceImpl implements UploadSessionService {

    private final UploadSessionRepository sessionRepository;
    private final UploadAuthorization authorization;
    private final UploadCancellationService cancellationService;
    private final ConversationAccessService conversationAccessService;
    private final MediaUploadProperties properties;
    private final Clock clock;

    public UploadSessionServiceImpl(
            UploadSessionRepository sessionRepository,
            UploadAuthorization authorization,
            UploadCancellationService cancellationService,
            ConversationAccessService conversationAccessService,
            MediaUploadProperties properties,
            @Qualifier("mediaClock") Clock clock) {
        this.sessionRepository = sessionRepository;
        this.authorization = authorization;
        this.cancellationService = cancellationService;
        this.conversationAccessService = conversationAccessService;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(timeout = 10)
    @Override
    public UploadSessionResponse createListingSession(UUID ownerId) {
        // Tạo phiên mới cho bài đăng với thời hạn mặc định (30 phút)
        Instant expiresAt = clock.instant().plus(properties.getSessionTtl());
        UploadSession saved = sessionRepository.save(
                UploadSession.builder()
                        .ownerId(ownerId)
                        .purpose(UploadPurpose.LISTING)
                        .expiresAt(expiresAt)
                        .closed(false)
                        .build());
        return new UploadSessionResponse(saved.getId(), saved.getPurpose(), saved.getExpiresAt());
    }

    @Transactional(timeout = 10)
    @Override
    public UploadSessionResponse createChatSession(UUID ownerId, UUID conversationId) {
        // Kiểm tra quyền gửi tin nhắn CHAT_SEND và tư cách thành viên cuộc trò chuyện
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities().stream().noneMatch(a -> "CHAT_SEND".equals(a.getAuthority()))) {
            throw new ForbiddenException("Không có quyền gửi file chat");
        }
        conversationAccessService.requireMember(ownerId, conversationId, false);

        // Tạo phiên gắn cố định với conversationId để không thể đổi cuộc trò chuyện về sau
        Instant expiresAt = clock.instant().plus(properties.getSessionTtl());
        UploadSession saved = sessionRepository.save(
                UploadSession.builder()
                        .ownerId(ownerId)
                        .purpose(UploadPurpose.CHAT)
                        .conversationId(conversationId)
                        .expiresAt(expiresAt)
                        .closed(false)
                        .build());
        return new UploadSessionResponse(saved.getId(), saved.getPurpose(), saved.getExpiresAt());
    }

    @Transactional(timeout = 10)
    @Override
    public void heartbeat(UUID ownerId, UUID sessionId) {
        // Khóa phiên để tránh cuộc đua giữa heartbeat và reaper đóng phiên hết hạn
        UploadSession session = authorization.session(ownerId, sessionId, true);
        Instant now = clock.instant();
        if (session.isClosed()) {
            throw MediaException.conflict("UPLOAD_CANCELLED");
        }
        if (!now.isBefore(session.getExpiresAt())) {
            throw MediaException.conflict("UPLOAD_EXPIRED");
        }
        session.setExpiresAt(now.plus(properties.getSessionTtl()));
    }

    @Override
    public void cancel(UUID ownerId, UUID sessionId) {
        // Ủy quyền hoàn toàn cho UploadCancellationService (không rollback ý định hủy vì MinIO)
        cancellationService.cancelSession(ownerId, sessionId);
    }
}
