package com.chosinhvien.backend.messaging.service.impl;

import static com.chosinhvien.backend.messaging.common.ChatAttachmentState.AVAILABLE;
import static com.chosinhvien.backend.messaging.common.ChatAttachmentState.CANCELLED;
import static com.chosinhvien.backend.messaging.common.ChatAttachmentState.PENDING_UPLOAD;

import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.exception.BaseBusinessException;
import com.chosinhvien.backend.common.exception.ErrorCode;
import com.chosinhvien.backend.common.exception.ForbiddenException;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.messaging.dto.request.ChatAttachmentCreateRequest;
import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import com.chosinhvien.backend.messaging.repository.ChatAttachmentRepository;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import java.text.Normalizer;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChatAttachmentStateService {

    private static final Set<String> ALLOWED_TYPES = Set.of(
            "application/octet-stream",
            "application/pdf",
            "text/plain",
            "image/png",
            "image/jpeg",
            "image/webp"
    );

    private final ChatAttachmentRepository repository;
    private final UserRepository users;
    private final MessageRepository messages;
    private final ConversationAccessService access;

    @Transactional(timeout = 10)
    public ChatAttachment create(UUID account, UUID conversation, ChatAttachmentCreateRequest request) {
        access.requireMember(account, conversation, true);
        users.lockForChatQuota(account).orElseThrow(() -> new ForbiddenException("Không có quyền gửi file"));

        String filename = filename(request.filename());
        validateCreateRequest(request);

        Optional<ChatAttachment> previous = repository.lock(request.id());
        if (previous.isPresent()) {
            return verifyExistingIdempotent(previous.get(), account, conversation, filename, request);
        }

        Instant now = Instant.now();

        return repository.save(
                ChatAttachment.builder()
                        .id(request.id())
                        .ownerId(account)
                        .conversationId(conversation)
                        .filename(filename)
                        .declaredType(request.contentType())
                        .sizeBytes(request.sizeBytes())
                        .sha256(request.sha256())
                        .state(PENDING_UPLOAD)
                        .createdAt(now)
                        .expiresAt(now.plus(1, ChronoUnit.HOURS))
                        .nextAttemptAt(now)
                        .build()
        );
    }

    @Transactional(readOnly = true)
    public ChatAttachment view(UUID account, UUID id) {
        ChatAttachment attachment = repository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy file"));
        access.requireMember(account, attachment.getConversationId(), false);

        return attachment;
    }

    @Transactional(timeout = 10)
    public ChatAttachment cancel(UUID account, UUID id) {
        ChatAttachment attachment = owner(account, id);
        if (messages.existsByAttachmentId(id)) {
            throw conflict();
        }

        attachment.setState(CANCELLED);
        clearLease(attachment);

        return attachment;
    }

    @Transactional(timeout = 10)
    public ChatAttachment forMessage(UUID account, UUID conversation, UUID id) {
        ChatAttachment attachment = owner(account, id);
        if (!attachment.getConversationId().equals(conversation)
                || attachment.getState() != AVAILABLE
                || !Instant.now().isBefore(attachment.getExpiresAt())
                || messages.existsByAttachmentId(id)) {
            throw conflict();
        }

        return attachment;
    }

    private void validateCreateRequest(ChatAttachmentCreateRequest request) {
        if (request.id() == null
                || request.sizeBytes() < 0
                || request.sizeBytes() > 10L * 1024 * 1024
                || request.sha256() == null
                || !request.sha256().matches("[0-9a-f]{64}")
                || !ALLOWED_TYPES.contains(request.contentType())) {
            throw invalid();
        }
    }

    private ChatAttachment verifyExistingIdempotent(
            ChatAttachment existing,
            UUID account,
            UUID conversation,
            String filename,
            ChatAttachmentCreateRequest request
    ) {
        if (!existing.getOwnerId().equals(account)
                || !existing.getConversationId().equals(conversation)
                || !existing.getFilename().equals(filename)
                || existing.getSizeBytes() != request.sizeBytes()
                || !existing.getSha256().equals(request.sha256())
                || !existing.getDeclaredType().equals(request.contentType())) {
            throw conflict();
        }

        return existing;
    }

    private ChatAttachment owner(UUID account, UUID id) {
        ChatAttachment attachment = repository.lock(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy file"));
        access.requireMember(account, attachment.getConversationId(), false);

        if (!account.equals(attachment.getOwnerId())) {
            throw new ForbiddenException("Không có quyền thay đổi file");
        }

        return attachment;
    }

    private void clearLease(ChatAttachment attachment) {
        attachment.setLeaseToken(null);
        attachment.setLeaseUntil(null);
    }

    static String filename(String raw) {
        if (raw == null) {
            throw invalid();
        }

        String name = Normalizer.normalize(raw.replace('\\', '/'), Normalizer.Form.NFC);
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cc}\\p{Cf}]", "").trim();

        if (name.isBlank() || name.length() > 255 || name.equals(".") || name.equals("..")) {
            throw invalid();
        }

        return name;
    }

    static BaseBusinessException invalid() {
        return new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_INVALID);
    }

    static BaseBusinessException conflict() {
        return new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_CONFLICT);
    }
}
