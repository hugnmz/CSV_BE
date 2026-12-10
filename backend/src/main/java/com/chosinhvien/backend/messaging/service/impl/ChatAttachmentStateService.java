package com.chosinhvien.backend.messaging.service.impl;

import static com.chosinhvien.backend.messaging.common.ChatAttachmentState.AVAILABLE;
import static com.chosinhvien.backend.messaging.common.ChatAttachmentState.CANCELLED;
import static com.chosinhvien.backend.messaging.common.ChatAttachmentState.PENDING_UPLOAD;
import static com.chosinhvien.backend.messaging.common.ChatAttachmentState.QUARANTINED;
import static com.chosinhvien.backend.messaging.common.ChatAttachmentState.REJECTED;
import static com.chosinhvien.backend.messaging.common.ChatAttachmentState.SCANNING;
import static com.chosinhvien.backend.messaging.common.ChatAttachmentState.UPLOADING;

import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.exception.BaseBusinessException;
import com.chosinhvien.backend.common.exception.ErrorCode;
import com.chosinhvien.backend.common.exception.ForbiddenException;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import com.chosinhvien.backend.messaging.config.ChatAttachmentProperties;
import com.chosinhvien.backend.messaging.dto.request.ChatAttachmentCreateRequest;
import com.chosinhvien.backend.messaging.entity.ChatAttachment;
import com.chosinhvien.backend.messaging.repository.ChatAttachmentOrphanRepository;
import com.chosinhvien.backend.messaging.repository.ChatAttachmentRepository;
import com.chosinhvien.backend.messaging.repository.MessageRepository;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import com.chosinhvien.backend.messaging.service.model.AttachmentWork;
import com.chosinhvien.backend.messaging.service.model.StorageObjectRef;
import java.text.Normalizer;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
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
    private final ChatAttachmentOrphanRepository orphans;
    private final UserRepository users;
    private final MessageRepository messages;
    private final ConversationAccessService access;
    private final ChatAttachmentProperties properties;

    @Transactional(timeout = 10)
    public ChatAttachment create(UUID account, UUID conversation, ChatAttachmentCreateRequest request) {
        enabled();
        access.requireMember(account, conversation, true);
        users.lockForChatQuota(account).orElseThrow(() -> new ForbiddenException("Không có quyền gửi file"));

        String filename = filename(request.filename());
        validateCreateRequest(request);

        Optional<ChatAttachment> previous = repository.lock(request.id());
        if (previous.isPresent()) {
            return verifyExistingIdempotent(previous.get(), account, conversation, filename, request);
        }

        Instant now = Instant.now();
        Instant since = now.minus(1, ChronoUnit.DAYS);

        if (repository.reservedBytes(account, since) > properties.getDailyBytes() - request.sizeBytes()
                || repository.countByOwnerIdAndCreatedAtGreaterThanEqual(account, since) >= properties.getDailyFiles()) {
            throw new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_QUOTA);
        }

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
        enabled();

        ChatAttachment attachment = repository.findById(id)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy file"));
        access.requireMember(account, attachment.getConversationId(), false);

        return attachment;
    }

    @Transactional(timeout = 10)
    public AttachmentWork beginUpload(UUID account, UUID id) {
        enabled();

        ChatAttachment attachment = owner(account, id);
        Instant now = Instant.now();

        if (attachment.getState() != PENDING_UPLOAD || !now.isBefore(attachment.getExpiresAt())) {
            throw conflict();
        }

        AttachmentWork work = lease(attachment, UPLOADING, now);
        attachment.setObjectKey("quarantine/" + id + "/" + work.token());

        return work;
    }

    @Transactional(timeout = 10)
    public ChatAttachment uploaded(UUID id, UUID token, StorageObjectRef object, String contentType) {
        ChatAttachment attachment = leased(id, token, UPLOADING);

        attachment.setObjectKey(object.key());
        attachment.setObjectVersion(object.version());
        attachment.setContentType(contentType);
        attachment.setState(QUARANTINED);
        attachment.setExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS));
        attachment.setNextAttemptAt(Instant.now());
        clearLease(attachment);

        return attachment;
    }

    @Transactional(timeout = 10)
    public void uploadFailed(UUID id, UUID token) {
        ChatAttachment attachment = repository.lock(id).orElseThrow();
        if (!Objects.equals(attachment.getLeaseToken(), token)) {
            return;
        }

        attachment.setState(REJECTED);
        clearLease(attachment);
    }

    @Transactional(timeout = 10)
    public void retainUncommittedObject(UUID id, StorageObjectRef object, boolean candidate) {
        ChatAttachment attachment = repository.lock(id).orElseThrow();

        if (attachment.getState() == AVAILABLE) {
            if (!object.key().equals(attachment.getObjectKey())) {
                orphans.enqueue(object.key(), id);
            }
            return;
        }

        if (candidate) {
            if (attachment.getCandidateKey() == null) {
                attachment.setCandidateKey(object.key());
            } else if (!object.key().equals(attachment.getCandidateKey())) {
                orphans.enqueue(object.key(), id);
            }
            return;
        }

        if (attachment.getObjectKey() == null || attachment.getObjectKey().equals(object.key())) {
            attachment.setObjectKey(object.key());
            attachment.setObjectVersion(object.version());
        } else {
            orphans.enqueue(object.key(), id);
        }
    }

    @Transactional(timeout = 10)
    public AttachmentWork beginScan(UUID id) {
        ChatAttachment attachment = repository.lock(id).orElseThrow();
        Instant now = Instant.now();

        if (attachment.getState() != QUARANTINED || attachment.getNextAttemptAt().isAfter(now)) {
            return null;
        }

        attachment.setScanAttempts(attachment.getScanAttempts() + 1);
        if (attachment.getCandidateKey() != null) {
            return null;
        }

        AttachmentWork work = lease(attachment, SCANNING, now);
        attachment.setCandidateKey("available/" + id + "/" + work.token());

        return work;
    }

    @Transactional(timeout = 10)
    public void scanned(UUID id, UUID token, StorageObjectRef approved, boolean infected) {
        ChatAttachment attachment = leased(id, token, SCANNING);
        attachment.setState(infected ? REJECTED : AVAILABLE);

        if (!infected) {
            String quarantine = attachment.getObjectKey();
            attachment.setObjectKey(approved.key());
            attachment.setObjectVersion(approved.version());
            attachment.setCandidateKey(quarantine);
        }

        clearLease(attachment);
    }

    @Transactional(timeout = 10)
    public void scanFailed(UUID id, UUID token) {
        ChatAttachment attachment = repository.lock(id).orElseThrow();
        if (!Objects.equals(attachment.getLeaseToken(), token)) {
            return;
        }

        attachment.setState(QUARANTINED);
        attachment.setNextAttemptAt(
                Instant.now().plusSeconds(Math.min(3600, 30L << Math.min(attachment.getScanAttempts(), 6)))
        );
        clearLease(attachment);
    }

    @Transactional(timeout = 10)
    public ChatAttachment cancel(UUID account, UUID id) {
        enabled();

        ChatAttachment attachment = owner(account, id);
        if (messages.existsByAttachmentId(id)) {
            throw conflict();
        }

        attachment.setState(CANCELLED);
        clearLease(attachment);

        return attachment;
    }

    @Transactional(timeout = 10)
    public ChatAttachment maintenance(UUID id) {
        ChatAttachment attachment = repository.lock(id).orElseThrow();
        Instant now = Instant.now();

        if ((attachment.getState() == UPLOADING || attachment.getState() == SCANNING)
                && attachment.getLeaseUntil() != null
                && !now.isBefore(attachment.getLeaseUntil())) {
            attachment.setState(attachment.getState() == UPLOADING ? REJECTED : QUARANTINED);
            clearLease(attachment);
            attachment.setNextAttemptAt(now);
        }

        if (!now.isBefore(attachment.getExpiresAt()) && !messages.existsByAttachmentId(id)) {
            attachment.setState(CANCELLED);
            clearLease(attachment);
        }

        return attachment;
    }

    @Transactional(timeout = 10)
    public void deleted(UUID id, String key) {
        ChatAttachment attachment = repository.lock(id).orElseThrow();

        if (key.equals(attachment.getCandidateKey())) {
            attachment.setCandidateKey(null);
        }

        if (key.equals(attachment.getObjectKey())
                && (attachment.getState() == CANCELLED || attachment.getState() == REJECTED)) {
            attachment.setObjectKey(null);
            attachment.setObjectVersion(null);
        }
    }

    @Transactional(timeout = 10)
    public ChatAttachment forMessage(UUID account, UUID conversation, UUID id) {
        enabled();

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

    private ChatAttachment leased(UUID id, UUID token, ChatAttachmentState state) {
        ChatAttachment attachment = repository.lock(id).orElseThrow();

        if (attachment.getState() != state
                || !Objects.equals(token, attachment.getLeaseToken())
                || !Instant.now().isBefore(attachment.getLeaseUntil())) {
            throw conflict();
        }

        return attachment;
    }

    private AttachmentWork lease(ChatAttachment attachment, ChatAttachmentState state, Instant now) {
        UUID token = UUID.randomUUID();
        attachment.setState(state);
        attachment.setLeaseToken(token);
        attachment.setLeaseUntil(now.plusSeconds(120));

        return new AttachmentWork(attachment, token);
    }

    private void clearLease(ChatAttachment attachment) {
        attachment.setLeaseToken(null);
        attachment.setLeaseUntil(null);
    }

    private void enabled() {
        if (!properties.isEnabled()) {
            throw new BaseBusinessException(ErrorCode.CHAT_ATTACHMENT_UNAVAILABLE);
        }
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
