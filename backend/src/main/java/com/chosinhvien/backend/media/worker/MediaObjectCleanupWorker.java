package com.chosinhvien.backend.media.worker;

import com.chosinhvien.backend.media.common.ObjectRole;
import com.chosinhvien.backend.media.common.TransferMode;
import com.chosinhvien.backend.media.entity.MediaObject;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.repository.MediaObjectRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.storage.UploadObjectStorage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Worker dọn vật lý các MediaObject đã có ý định xóa (deleteRequested=true, deletedAt=null).
 * Xóa toàn bộ version trên MinIO ngoài transaction DB; chỉ ghi deletedAt sau khi xóa thành công.
 */
@Component
@Slf4j
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class MediaObjectCleanupWorker {

    private static final int BATCH_SIZE = 25;

    private final MediaObjectRepository objectRepository;
    private final MediaUploadRepository uploadRepository;
    private final UploadObjectStorage storage;
    private final TransactionTemplate txTemplate;
    private final Clock clock;

    public MediaObjectCleanupWorker(
            MediaObjectRepository objectRepository,
            MediaUploadRepository uploadRepository,
            UploadObjectStorage storage,
            TransactionTemplate txTemplate,
            @Qualifier("mediaClock") Clock clock) {
        this.objectRepository = objectRepository;
        this.uploadRepository = uploadRepository;
        this.storage = storage;
        this.txTemplate = txTemplate;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 30_000, scheduler = "mediaScheduler")
    public void cleanupDueObjects() {
        List<UUID> dueIds = objectRepository.due(clock.instant(), PageRequest.of(0, BATCH_SIZE));
        for (UUID objectId : dueIds) {
            deleteOne(objectId);
        }
    }

    private void deleteOne(UUID objectId) {
        // Đọc tọa độ object và kiểm tra có cần abort multipart hay không trong transaction ngắn
        CleanupTarget target = txTemplate.execute(status -> {
            MediaObject obj = objectRepository.findById(objectId).orElse(null);
            if (obj == null || !obj.isDeleteRequested() || obj.getDeletedAt() != null) {
                return null;
            }
            MediaUpload upload = obj.getRole() == ObjectRole.SOURCE
                    ? uploadRepository.findById(obj.getUploadId()).orElse(null)
                    : null;
            return new CleanupTarget(obj.getId(), obj.getBucket(), obj.getObjectKey(), upload);
        });

        if (target == null) {
            return;
        }

        try {
            // Nếu là bản SOURCE multipart đang dở, gửi lệnh abort trước rồi xóa toàn bộ version
            if (target.sourceUpload() != null
                    && target.sourceUpload().getMode() == TransferMode.MULTIPART
                    && target.sourceUpload().getMultipartId() != null) {
                storage.abort(target.sourceUpload());
            }
            storage.deleteAllVersions(target.bucket(), target.objectKey());

            // Ghi nhận deletedAt chỉ khi MinIO đã xóa sạch toàn bộ version không lỗi
            txTemplate.executeWithoutResult(status -> objectRepository.lock(target.objectId()).ifPresent(obj -> {
                if (obj.isDeleteRequested() && obj.getDeletedAt() == null) {
                    obj.setDeletedAt(clock.instant());
                }
            }));
        } catch (Exception ex) {
            // Nếu xóa thất bại thì lùi lịch deleteAfter 5 phút để retry, không làm mất deletion intent
            log.warn("Xóa object thất bại cho mediaObjectId={}, sẽ thử lại sau", target.objectId(), ex);
            txTemplate.executeWithoutResult(status -> objectRepository.lock(target.objectId()).ifPresent(obj -> {
                if (obj.isDeleteRequested() && obj.getDeletedAt() == null) {
                    obj.setDeleteAfter(clock.instant().plus(Duration.ofMinutes(5)));
                }
            }));
        }
    }

    private record CleanupTarget(UUID objectId, String bucket, String objectKey, MediaUpload sourceUpload) {}
}
