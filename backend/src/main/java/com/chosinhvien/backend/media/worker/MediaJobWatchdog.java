package com.chosinhvien.backend.media.worker;

import com.chosinhvien.backend.media.common.JobStatus;
import com.chosinhvien.backend.media.common.UploadKind;
import com.chosinhvien.backend.media.config.MediaRabbitConfiguration;
import com.chosinhvien.backend.media.entity.MediaJob;
import com.chosinhvien.backend.media.entity.MediaOutbox;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.repository.MediaJobRepository;
import com.chosinhvien.backend.media.repository.MediaOutboxRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Watchdog phát hiện job bị rơi message (WAITING nhưng quá lâu chưa được worker nhận)
 * hoặc worker bị crash giữa chừng (RUNNING nhưng leaseUntil đã hết hạn) để phát lại qua outbox.
 */
@Component
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class MediaJobWatchdog {

    private static final int BATCH_SIZE = 20;
    private static final Duration REDISPATCH_THRESHOLD = Duration.ofMinutes(2);

    private final MediaJobRepository jobRepository;
    private final MediaUploadRepository uploadRepository;
    private final MediaOutboxRepository outboxRepository;
    private final Clock clock;

    public MediaJobWatchdog(
            MediaJobRepository jobRepository,
            MediaUploadRepository uploadRepository,
            MediaOutboxRepository outboxRepository,
            @Qualifier("mediaClock") Clock clock) {
        this.jobRepository = jobRepository;
        this.uploadRepository = uploadRepository;
        this.outboxRepository = outboxRepository;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 15_000, scheduler = "mediaScheduler")
    @Transactional(timeout = 10)
    public void recoverStuckJobs() {
        Instant now = clock.instant();
        Instant redispatchBefore = now.minus(REDISPATCH_THRESHOLD);
        List<UUID> dueIds = jobRepository.due(now, redispatchBefore, PageRequest.of(0, BATCH_SIZE));

        for (UUID jobId : dueIds) {
            MediaJob job = jobRepository.lock(jobId).orElse(null);
            if (job == null) {
                continue;
            }
            // Nếu đã có outbox chưa gửi đang chờ relay thì không tạo trùng
            if (outboxRepository.existsByJobIdAndSentAtIsNull(jobId)) {
                continue;
            }

            // Phục hồi job RUNNING hết hạn lease về WAITING để phát lại sang queue
            if (job.getStatus() == JobStatus.RUNNING && job.getLeaseUntil() != null && !now.isBefore(job.getLeaseUntil())) {
                job.setStatus(JobStatus.WAITING);
                job.setLeaseToken(null);
                job.setLeaseUntil(null);
                job.setDispatchedAt(null);
            }

            if (job.getStatus() == JobStatus.WAITING) {
                MediaUpload upload = uploadRepository.findById(job.getUploadId()).orElse(null);
                if (upload == null) {
                    continue;
                }
                String routingKey = upload.getKind() == UploadKind.VIDEO
                        ? MediaRabbitConfiguration.VIDEO_QUEUE
                        : MediaRabbitConfiguration.LIGHT_QUEUE;
                job.setDispatchedAt(now);
                outboxRepository.save(
                        MediaOutbox.builder()
                                .jobId(job.getId())
                                .routingKey(routingKey)
                                .nextAttemptAt(now)
                                .attempts(0)
                                .build());
            }
        }
    }
}
