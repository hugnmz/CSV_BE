package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.listing.common.MarketPostStatus;
import com.chosinhvien.backend.listing.entity.MarketPost;
import com.chosinhvien.backend.listing.repository.MarketPostRepository;
import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.common.UploadStatus;
import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.dto.response.DownloadResponse;
import com.chosinhvien.backend.media.dto.response.PresignedDownloadUrlResponse;
import com.chosinhvien.backend.media.dto.response.ReferenceResponse;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.service.ListingFileDeliveryService;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Kiểm tra quyền tải và mở stream cho file tổng quát (PDF/Office/archive) đính kèm trong bài đăng.
 * Tách riêng transaction đọc DB (authorize) và thao tác stream I/O (open) để không giữ kết nối DB lâu.
 */
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Service
@RequiredArgsConstructor
public class ListingFileDeliveryServiceImpl implements ListingFileDeliveryService {

    private final MarketPostRepository marketPostRepository;
    private final MediaUploadRepository mediaUploadRepository;
    private final MediaObjectRepository mediaObjectRepository;
    private final UploadObjectStorage uploadObjectStorage;
    private final MediaUploadProperties properties;

    // Kiểm tra bài đăng còn được phép truy cập và xác định tọa độ object gốc đã kiểm dịch
    @Transactional(readOnly = true)
    @Override
    public ReferenceResponse authorize(UUID postId, UUID assetId) {
        // Dùng truy vấn chỉ đọc findById (không dùng PESSIMISTIC_WRITE trong transaction readOnly)
        MarketPost marketPost = marketPostRepository.findById(postId)
                .orElseThrow(() -> new NotFoundException("MarketPost", "postId", postId));

        // Chặn tải file nếu bài đăng đang bị ẩn hoặc đã xóa
        if (marketPost.getStatus() == MarketPostStatus.HIDDEN
                || marketPost.getStatus() == MarketPostStatus.DELETED) {
            throw new NotFoundException("Không tìm thấy file");
        }

        // Kiểm tra file thuộc đúng bài đăng, có loại FILE và đã hoàn tất kiểm dịch (READY)
        MediaUpload mediaUpload = mediaUploadRepository.findByMediaAssetId(assetId)
                .orElseThrow(() -> new NotFoundException("Không tìm thấy file"));

        if (!postId.equals(mediaUpload.getListingId())
                || mediaUpload.getKind() != UploadKind.FILE
                || mediaUpload.getStatus() != UploadStatus.READY) {
            throw new NotFoundException("Không tìm thấy file");
        }

        // Lấy object ORIGINAL còn được giữ lại trong sổ cái media_objects
        MediaObject object = mediaObjectRepository.findByUploadIdOrderById(mediaUpload.getId()).stream()
                .filter(o -> o.isRetained() && o.getRole() == ObjectRole.ORIGINAL)
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Không tìm thấy file"));

        long size = object.getFileSize() != null ? object.getFileSize() : mediaUpload.getSourceSize();
        return new ReferenceResponse(mediaUpload.getFilename(), size, object.getBucket(), object.getObjectKey());
    }

    // Mở stream đọc file trực tiếp từ MinIO private ngoài transaction DB
    @Override
    public DownloadResponse open(ReferenceResponse referenceResponse) {
        return new DownloadResponse(
                referenceResponse.filename(),
                referenceResponse.size(),
                uploadObjectStorage.read(referenceResponse.bucket(), referenceResponse.key(), null));
    }

    @Override
    public PresignedDownloadUrlResponse presignDownload(ReferenceResponse ref) {
        java.time.Duration ttl = properties.getPresignedGetTtl();
        String url = uploadObjectStorage.presignGetUrl(
                ref.bucket(), ref.key(), ttl, ref.filename(), "application/octet-stream");
        return new PresignedDownloadUrlResponse(
                url,
                null,
                ref.filename(),
                "application/octet-stream",
                java.time.Instant.now().plus(ttl));
    }
}
