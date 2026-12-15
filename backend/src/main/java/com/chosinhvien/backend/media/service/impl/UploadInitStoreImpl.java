package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.media.common.*;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.request.InitMediaUploadRequest;
import com.chosinhvien.backend.media.entity.MediaAsset;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.MediaAssetRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.repository.UploadSessionRepository;
import com.chosinhvien.backend.media.service.ChatUploadBridge;
import com.chosinhvien.backend.media.service.MediaFilePolicy;
import com.chosinhvien.backend.media.service.UploadAuthorization;
import com.chosinhvien.backend.media.service.UploadInitStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Transaction ngắn nguyên tử cho khởi tạo đơn/theo lô (tối đa 15 tệp):
 * - Không khóa bi quan dòng User (rate limit đã xử lý bằng RedisUploadRateLimiter ngoài DB).
 * - Không ghi MediaObject (role=SOURCE) vì bucket media-quarantine có S3 Lifecycle 1 ngày tự dọn.
 * - Hỗ trợ sourceSha256 tùy chọn (null) để client không phải hash file lớn trên trình duyệt.
 */
@Service
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class UploadInitStoreImpl implements UploadInitStore {

    private static final long SINGLE_POST_THRESHOLD_BYTES = 10L * 1024 * 1024;

    private final UserRepository userRepository;
    private final MediaUploadRepository uploadRepository;
    private final UploadSessionRepository sessionRepository;
    private final MediaAssetRepository assetRepository;
    private final UploadAuthorization authorization;
    private final MediaFilePolicy filePolicy;
    private final ChatUploadBridge chatUploadBridge;
    private final MediaUploadProperties properties;
    private final Clock clock;

    public UploadInitStoreImpl(
            UserRepository userRepository,
            MediaUploadRepository uploadRepository,
            UploadSessionRepository sessionRepository,
            MediaAssetRepository assetRepository,
            UploadAuthorization authorization,
            MediaFilePolicy filePolicy,
            ChatUploadBridge chatUploadBridge,
            MediaUploadProperties properties,
            @Qualifier("mediaClock") Clock clock) {
        this.userRepository = userRepository;
        this.uploadRepository = uploadRepository;
        this.sessionRepository = sessionRepository;
        this.assetRepository = assetRepository;
        this.authorization = authorization;
        this.filePolicy = filePolicy;
        this.chatUploadBridge = chatUploadBridge;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(timeout = 10)
    @Override
    public MediaUpload initialize(UUID ownerId, InitMediaUploadRequest request) {
        return initializeBatch(ownerId, List.of(request)).getFirst();
    }

    @Transactional(timeout = 10)
    @Override
    public List<MediaUpload> initializeBatch(UUID ownerId, List<InitMediaUploadRequest> requests) {
        if (requests == null || requests.isEmpty() || requests.size() > 15) {
            throw MediaException.invalid("INVALID_MEDIA_LIST");
        }

        // Bước 1: Kiểm tra chính sách toàn lô trên RAM trước khi đụng DB
        List<String> safeFilenames = new ArrayList<>(requests.size());
        List<UploadKind> kinds = new ArrayList<>(requests.size());
        for (InitMediaUploadRequest req : requests) {
            String safeName = filePolicy.filename(req.filename());
            UploadKind kind = filePolicy.kind(req.mimeType());
            filePolicy.validate(req.mimeType(), req.fileSize());
            safeFilenames.add(safeName);
            kinds.add(kind);
        }

        // Bước 2: Khóa toàn bộ các UploadSession liên quan trong 1 câu batch query (theo thứ tự UUID tăng dần)
        List<UUID> sessionIds = requests.stream()
                .map(InitMediaUploadRequest::sessionId)
                .distinct()
                .sorted()
                .toList();
        Map<UUID, UploadSession> sessionsById = sessionRepository.lockAllByIdInOrderById(sessionIds).stream()
                .collect(Collectors.toMap(UploadSession::getId, Function.identity()));

        Instant now = clock.instant();
        for (UUID sessionId : sessionIds) {
            UploadSession session = sessionsById.get(sessionId);
            if (session == null || !ownerId.equals(session.getOwnerId())) {
                // Giữ đúng ngữ nghĩa 404/403 của authorization.session
                authorization.session(ownerId, sessionId, false);
            }
            if (session.isClosed()) {
                throw MediaException.conflict("UPLOAD_CANCELLED");
            }
            if (!now.isBefore(session.getExpiresAt())) {
                throw MediaException.conflict("UPLOAD_EXPIRED");
            }
        }

        // Bước 3: Tra cứu lũy đẳng theo lô (1 query cho toàn bộ requestIds)
        List<UUID> requestIds = requests.stream().map(InitMediaUploadRequest::requestId).distinct().toList();
        Map<UUID, MediaUpload> existingByReq = uploadRepository.findByOwnerIdAndRequestIdIn(ownerId, requestIds)
                .stream()
                .collect(Collectors.toMap(MediaUpload::getRequestId, Function.identity()));

        // Bước 4: Khởi tạo từng bản ghi MediaUpload + MediaAsset / ChatAttachment
        List<MediaUpload> results = new ArrayList<>(requests.size());
        for (int i = 0; i < requests.size(); i++) {
            InitMediaUploadRequest req = requests.get(i);
            String safeFilename = safeFilenames.get(i);
            UploadKind kind = kinds.get(i);

            MediaUpload existing = existingByReq.get(req.requestId());
            if (existing != null) {
                if (!isSameInitRequest(existing, req, safeFilename)) {
                    throw MediaException.conflict("IDEMPOTENCY_CONFLICT");
                }
                results.add(existing);
                continue;
            }

            UploadSession session = sessionsById.get(req.sessionId());
            TransferMode mode = req.fileSize() > SINGLE_POST_THRESHOLD_BYTES
                    ? TransferMode.MULTIPART
                    : TransferMode.POST;
            String sourceKey = "quarantine/" + session.getId() + "/" + UUID.randomUUID();

            MediaUpload upload = MediaUpload.builder()
                    .sessionId(session.getId())
                    .ownerId(ownerId)
                    .requestId(req.requestId())
                    .purpose(session.getPurpose())
                    .kind(kind)
                    .status(UploadStatus.PENDING_UPLOAD)
                    .mode(mode)
                    .filename(safeFilename)
                    .declaredType(req.mimeType())
                    .sourceSize(req.fileSize())
                    .sourceSha256(req.sourceSha256())
                    .sourceBucket(properties.getQuarantineBucket())
                    .sourceKey(sourceKey)
                    .credentialExpiresAt(now.plus(properties.getCredentialTtl()))
                    .build();

            MediaUpload saved = uploadRepository.saveAndFlush(upload);

            if (session.getPurpose() == UploadPurpose.LISTING) {
                MediaAsset asset = assetRepository.save(
                        MediaAsset.builder()
                                .uploadedBy(userRepository.getReferenceById(ownerId))
                                .mediaType(mapAssetType(kind))
                                .objectKey(sourceKey)
                                .originalName(safeFilename)
                                .mimeType(req.mimeType())
                                .fileSize(req.fileSize())
                                .checksum(req.sourceSha256())
                                .status(MediaStatus.PENDING_UPLOAD)
                                .expiresAt(session.getExpiresAt())
                                .build());
                saved.setMediaAssetId(asset.getId());
            } else {
                chatUploadBridge.reserve(saved, session, req);
            }

            existingByReq.put(req.requestId(), saved);
            results.add(saved);
        }

        return results;
    }

    private boolean isSameInitRequest(MediaUpload existing, InitMediaUploadRequest request, String safeFilename) {
        return existing.getSessionId().equals(request.sessionId())
                && existing.getFilename().equals(safeFilename)
                && existing.getDeclaredType().equals(request.mimeType())
                && existing.getSourceSize() == request.fileSize()
                && Objects.equals(existing.getSourceSha256(), request.sourceSha256())
                && Objects.equals(existing.getChatAttachmentId(), request.chatAttachmentId());
    }

    private MediaAssetType mapAssetType(UploadKind kind) {
        return switch (kind) {
            case IMAGE -> MediaAssetType.IMAGE;
            case VIDEO -> MediaAssetType.VIDEO;
            case FILE -> MediaAssetType.FILE;
        };
    }
}
