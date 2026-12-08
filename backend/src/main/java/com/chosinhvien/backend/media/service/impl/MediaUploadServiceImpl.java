package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.TransferMode;
import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.request.InitMediaUploadRequest;
import com.chosinhvien.backend.media.dto.response.MediaUploadStatusResponse;
import com.chosinhvien.backend.media.dto.response.ObjectStat;
import com.chosinhvien.backend.media.dto.response.UploadCredentialsResponse;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.mapper.MediaStatusMapper;
import com.chosinhvien.backend.media.service.*;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Orchestrator mỏng điều phối luồng init, cấp credentials, confirm, status và cancel.
 * Mọi thao tác I/O với MinIO luôn chạy NGOÀI transaction DB để không giữ khóa dòng lâu.
 */
@Service
@Slf4j
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class MediaUploadServiceImpl implements MediaUploadService {

    private final UploadCapacityGuard capacityGuard;
    private final UploadInitStore initStore;
    private final UploadConfirmStore confirmStore;
    private final UploadAuthorization authorization;
    private final UploadCancellationService cancellationService;
    private final UploadObjectStorage storage;
    private final MediaStatusMapper statusMapper;
    private final MediaUploadProperties properties;
    private final Clock clock;

    public MediaUploadServiceImpl(
            UploadCapacityGuard capacityGuard,
            UploadInitStore initStore,
            UploadConfirmStore confirmStore,
            UploadAuthorization authorization,
            UploadCancellationService cancellationService,
            UploadObjectStorage storage,
            MediaStatusMapper statusMapper,
            MediaUploadProperties properties,
            @Qualifier("mediaClock") Clock clock) {
        this.capacityGuard = capacityGuard;
        this.initStore = initStore;
        this.confirmStore = confirmStore;
        this.authorization = authorization;
        this.cancellationService = cancellationService;
        this.storage = storage;
        this.statusMapper = statusMapper;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public MediaUploadStatusResponse init(UUID ownerId, InitMediaUploadRequest request) {
        // Kiểm tra backpressure hệ thống trước khi mở transaction giữ quota
        capacityGuard.requireCapacity();

        // Tạo bản ghi MediaUpload + đặt chỗ quota + ghi sổ cái MediaObject trong 1 transaction ngắn
        MediaUpload upload = initStore.initialize(ownerId, request);

        // Nếu là chế độ MULTIPART (> 10 MiB) và chưa có uploadId từ S3 thì khởi tạo ngoài transaction
        if (upload.getMode() == TransferMode.MULTIPART && upload.getMultipartId() == null) {
            String multipartId = storage.initiateMultipart(upload);
            upload = confirmStore.saveMultipartId(upload.getId(), multipartId);
        }

        return statusMapper.response(upload);
    }

    @Override
    public UploadCredentialsResponse credentials(UUID ownerId, UUID uploadId) {
        // Kiểm tra quyền sở hữu và trạng thái hợp lệ trước khi ký URL
        MediaUpload upload = authorization.upload(ownerId, uploadId, false);
        UploadSession session = authorization.session(ownerId, upload.getSessionId(), false);
        Instant now = clock.instant();

        if (upload.getStatus() != UploadStatus.PENDING_UPLOAD) {
            throw MediaException.conflict("UPLOAD_NOT_PENDING");
        }
        if (session.isClosed()) {
            throw MediaException.conflict("UPLOAD_CANCELLED");
        }
        if (!now.isBefore(session.getExpiresAt())) {
            throw MediaException.conflict("UPLOAD_EXPIRED");
        }

        // Bù khởi tạo multipartId nếu lần init trước bị gián đoạn ngay sau khi commit DB
        if (upload.getMode() == TransferMode.MULTIPART && upload.getMultipartId() == null) {
            String multipartId = storage.initiateMultipart(upload);
            upload = confirmStore.saveMultipartId(upload.getId(), multipartId);
        }

        // Tính hạn URL ký mới (không vượt quá hạn phiên soạn thảo) và cập nhật DB
        Instant expiresAt = now.plus(properties.getCredentialTtl());
        if (expiresAt.isAfter(session.getExpiresAt())) {
            expiresAt = session.getExpiresAt();
        }
        upload = confirmStore.updateCredentialExpiry(ownerId, uploadId, expiresAt);

        // Ký POST Policy hoặc trả thông số phiên multipart ngoài transaction
        return storage.credentials(upload, expiresAt);
    }

    @Override
    public MediaUploadStatusResponse confirm(UUID ownerId, UUID uploadId) {
        // Kiểm tra nhanh ngoài transaction: nếu đã PROCESSING/READY thì trả về ngay không cần gọi MinIO
        MediaUpload current = authorization.upload(ownerId, uploadId, false);
        if (current.getStatus() == UploadStatus.PROCESSING || current.getStatus() == UploadStatus.READY) {
            return statusMapper.response(current);
        }

        // Gọi HEAD/statObject tới MinIO ngoài transaction DB
        ObjectStat stat = storage.stat(current);

        // Commit trạng thái PROCESSING + MediaJob + MediaOutbox nguyên tử trong transaction ngắn
        MediaUpload confirmed = confirmStore.confirm(ownerId, uploadId, stat);
        return statusMapper.response(confirmed);
    }

    @Transactional(readOnly = true)
    @Override
    public MediaUploadStatusResponse status(UUID ownerId, UUID uploadId) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, false);
        return statusMapper.response(upload);
    }

    @Override
    public void cancel(UUID ownerId, UUID uploadId) {
        // Đọc thông tin upload trước khi hủy để biết có cần gửi lệnh abort multipart hay không
        MediaUpload upload = authorization.upload(ownerId, uploadId, false);

        // Ghi ý định hủy bền vững trong DB (không bao giờ rollback ý định hủy nếu MinIO lỗi)
        cancellationService.cancel(ownerId, uploadId);

        // Best-effort abort multipart ngoài transaction; nếu thất bại thì reaper/lifecycle sẽ dọn sau
        if (upload.getMode() == TransferMode.MULTIPART && upload.getMultipartId() != null) {
            try {
                storage.abort(upload);
            } catch (Exception ex) {
                log.warn("Không thể abort multipart ngay khi cancel uploadId={}, sẽ để reaper dọn sau", uploadId, ex);
            }
        }
    }
}
