package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.common.TransferMode;
import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.request.CompleteMultipartRequest;
import com.chosinhvien.backend.media.dto.request.MultipartPartRequest;
import com.chosinhvien.backend.media.dto.request.PartUrlsRequest;
import com.chosinhvien.backend.media.dto.response.MultipartStatusResponse;
import com.chosinhvien.backend.media.dto.response.PartUrlResponse;
import com.chosinhvien.backend.media.dto.response.PartUrlsResponse;
import com.chosinhvien.backend.media.dto.response.UploadedPart;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.entity.UploadSession;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.MultipartUploadService;
import com.chosinhvien.backend.media.service.UploadAuthorization;
import com.chosinhvien.backend.media.service.UploadCancellationService;
import com.chosinhvien.backend.media.service.UploadConfirmStore;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import com.chosinhvien.backend.media.storage.impl.UploadObjectStorageImpl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Triển khai luồng Multipart Upload (> 10 MiB).
 * Sử dụng uploadId lưu trên server, kiểm tra thứ tự/số lượng part và chạy I/O MinIO ngoài transaction DB.
 */
@Service
@Slf4j
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class MultipartUploadServiceImpl implements MultipartUploadService {

    private final UploadAuthorization authorization;
    private final UploadConfirmStore confirmStore;
    private final UploadCancellationService cancellationService;
    private final UploadObjectStorage storage;
    private final MediaUploadProperties properties;
    private final Clock clock;

    public MultipartUploadServiceImpl(
            UploadAuthorization authorization,
            UploadConfirmStore confirmStore,
            UploadCancellationService cancellationService,
            UploadObjectStorage storage,
            MediaUploadProperties properties,
            @Qualifier("mediaClock") Clock clock) {
        this.authorization = authorization;
        this.confirmStore = confirmStore;
        this.cancellationService = cancellationService;
        this.storage = storage;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public PartUrlsResponse partUrls(UUID ownerId, UUID uploadId, PartUrlsRequest request) {
        MediaUpload upload = requireActiveMultipart(ownerId, uploadId);
        int maxExpectedParts = expectedPartCount(upload.getSourceSize());

        // Kiểm tra không trùng số part và không vượt quá tổng số part tính theo kích thước đã khai báo
        Set<Integer> uniqueParts = new HashSet<>(request.partNumbers());
        if (uniqueParts.size() != request.partNumbers().size()) {
            throw MediaException.invalid("DUPLICATE_PART_NUMBER");
        }
        for (Integer partNumber : uniqueParts) {
            if (partNumber < 1 || partNumber > maxExpectedParts) {
                throw MediaException.invalid("INVALID_PART_NUMBER");
            }
        }

        // Gia hạn hạn URL ký và cấp presigned PUT URL theo lô
        Instant expiresAt = clock.instant().plus(properties.getCredentialTtl());
        confirmStore.updateCredentialExpiry(ownerId, uploadId, expiresAt);
        List<PartUrlResponse> urls = storage.partUrls(upload, request.partNumbers(), expiresAt);
        return new PartUrlsResponse(upload.getId(), expiresAt, urls);
    }

    @Override
    public MultipartStatusResponse parts(UUID ownerId, UUID uploadId) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, false);
        if (upload.getMode() != TransferMode.MULTIPART) {
            throw MediaException.invalid("NOT_MULTIPART_UPLOAD");
        }

        // Nếu object nguồn đã hoàn tất trên MinIO thì báo completed=true để client chuyển sang confirm
        if (storage.stat(upload) != null) {
            return new MultipartStatusResponse(true, List.of());
        }

        List<UploadedPart> uploaded = storage.parts(upload);
        return new MultipartStatusResponse(false, uploaded);
    }

    @Override
    public void complete(UUID ownerId, UUID uploadId, CompleteMultipartRequest request) {
        MediaUpload upload = requireActiveMultipart(ownerId, uploadId);

        // Nếu object đã tồn tại (do lần complete trước thành công nhưng client mất response) -> trả thành công lũy đẳng
        if (storage.stat(upload) != null) {
            return;
        }

        // Kiểm tra danh sách part liên tục từ 1..N và đúng số part tối đa cho phép
        List<MultipartPartRequest> sorted = request.parts().stream()
                .sorted(Comparator.comparingInt(MultipartPartRequest::partNumber))
                .toList();

        int maxExpectedParts = expectedPartCount(upload.getSourceSize());
        if (sorted.size() > maxExpectedParts) {
            throw MediaException.invalid("TOO_MANY_PARTS");
        }
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).partNumber() != i + 1) {
                throw MediaException.invalid("NON_CONTIGUOUS_PARTS");
            }
        }

        // Gửi lệnh ghép part lên MinIO sử dụng multipartId do server quản lý
        storage.complete(upload, sorted);
    }

    @Override
    public void abort(UUID ownerId, UUID uploadId) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, false);
        if (upload.getMode() != TransferMode.MULTIPART) {
            throw MediaException.invalid("NOT_MULTIPART_UPLOAD");
        }

        // Đánh dấu hủy upload trong DB trước để ngăn attach tranh chấp
        cancellationService.cancel(ownerId, uploadId);

        // Best-effort hủy phiên multipart trên MinIO
        try {
            storage.abort(upload);
        } catch (Exception ex) {
            log.warn("Không thể abort multipart ngay cho uploadId={}, sẽ để reaper dọn sau", uploadId, ex);
        }
    }

    private MediaUpload requireActiveMultipart(UUID ownerId, UUID uploadId) {
        MediaUpload upload = authorization.upload(ownerId, uploadId, false);
        UploadSession session = authorization.session(ownerId, upload.getSessionId(), false);
        Instant now = clock.instant();

        if (upload.getMode() != TransferMode.MULTIPART) {
            throw MediaException.invalid("NOT_MULTIPART_UPLOAD");
        }
        if (upload.getStatus() != UploadStatus.PENDING_UPLOAD) {
            throw MediaException.conflict("UPLOAD_NOT_PENDING");
        }
        if (session.isClosed()) {
            throw MediaException.conflict("UPLOAD_CANCELLED");
        }
        if (!now.isBefore(session.getExpiresAt())) {
            throw MediaException.conflict("UPLOAD_EXPIRED");
        }
        if (upload.getMultipartId() == null) {
            throw MediaException.conflict("MULTIPART_NOT_INITIALIZED");
        }
        return upload;
    }

    private int expectedPartCount(long fileSize) {
        long chunk = UploadObjectStorageImpl.MULTIPART_CHUNK_BYTES;
        return (int) Math.max(1, (fileSize + chunk - 1) / chunk);
    }
}
