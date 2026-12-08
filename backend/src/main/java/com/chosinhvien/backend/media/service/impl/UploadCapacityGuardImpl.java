package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.repository.MediaOutboxRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.service.UploadCapacityGuard;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Triển khai bảo vệ backpressure mềm cho toàn bộ pipeline upload, truy vấn hoàn toàn qua Spring Data JPA Repository.
 */
@Component
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class UploadCapacityGuardImpl implements UploadCapacityGuard {

    private static final Duration STALLED_OUTBOX_WINDOW = Duration.ofMinutes(5);

    private final MediaUploadRepository mediaUploadRepository;
    private final MediaOutboxRepository mediaOutboxRepository;
    private final MediaUploadProperties properties;
    private final Clock clock;

    public UploadCapacityGuardImpl(
            MediaUploadRepository mediaUploadRepository,
            MediaOutboxRepository mediaOutboxRepository,
            MediaUploadProperties properties,
            @Qualifier("mediaClock") Clock clock) {
        this.mediaUploadRepository = mediaUploadRepository;
        this.mediaOutboxRepository = mediaOutboxRepository;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @Override
    public void requireCapacity() {
        // Đếm tổng số upload đang chờ hoặc đang xử lý trên toàn hệ thống
        long backlog = mediaUploadRepository.countActiveBacklog();

        // Kiểm tra xem có bản ghi outbox nào bị kẹt chưa gửi sang RabbitMQ quá 5 phút hay không
        Instant threshold = clock.instant().minus(STALLED_OUTBOX_WINDOW);
        boolean stalled = mediaOutboxRepository.existsStalledBefore(threshold);

        // Từ chối cấp upload mới với lỗi 503 có thể retry nếu pipeline quá tải hoặc broker gặp sự cố
        if (backlog >= properties.getProcessingBacklog() || stalled) {
            throw MediaException.unavailable();
        }
    }
}
