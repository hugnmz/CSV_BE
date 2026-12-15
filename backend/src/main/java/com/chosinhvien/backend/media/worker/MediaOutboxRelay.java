package com.chosinhvien.backend.media.worker;

import com.chosinhvien.backend.media.config.MediaRabbitConfiguration;
import com.chosinhvien.backend.media.dto.response.MediaJobPayload;
import com.chosinhvien.backend.media.entity.MediaJob;
import com.chosinhvien.backend.media.entity.MediaOutbox;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.model.OutboxDispatch;
import com.chosinhvien.backend.media.repository.MediaJobRepository;
import com.chosinhvien.backend.media.repository.MediaOutboxRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
import com.chosinhvien.backend.media.service.MediaOutboxDispatcher;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Outbox Relay đẩy sự kiện xử lý VIDEO sang RabbitMQ (media.video):
 * - Hỗ trợ dispatch ngay tức thì sau commit DB (afterCommit) qua Virtual Thread.
 * - Vẫn giữ @Scheduled fallback mỗi 5s để đảm bảo at-least-once nếu broker lỗi tạm thời.
 */
@Component
@Slf4j
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class MediaOutboxRelay implements MediaOutboxDispatcher {

    private static final int BATCH_SIZE = 20;
    private static final int PIPELINE_VERSION = 2;
    private static final Duration RELAY_LEASE = Duration.ofSeconds(30);

    private final MediaOutboxRepository outboxRepository;
    private final MediaJobRepository jobRepository;
    private final MediaUploadRepository uploadRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate txTemplate;
    private final Clock clock;
    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public MediaOutboxRelay(
            MediaOutboxRepository outboxRepository,
            MediaJobRepository jobRepository,
            MediaUploadRepository uploadRepository,
            @Qualifier("mediaRabbitTemplate") RabbitTemplate rabbitTemplate,
            ObjectMapper objectMapper,
            TransactionTemplate txTemplate,
            @Qualifier("mediaClock") Clock clock) {
        this.outboxRepository = outboxRepository;
        this.jobRepository = jobRepository;
        this.uploadRepository = uploadRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.txTemplate = txTemplate;
        this.clock = clock;
    }

    @Override
    public void dispatchAsync(UUID outboxId) {
        virtualExecutor.submit(() -> {
            try {
                processOne(outboxId);
            } catch (Exception ex) {
                log.debug("Immediate outbox dispatch lỗi cho id={}, scheduler fallback sẽ xử lý lại", outboxId, ex);
            }
        });
    }

    @Scheduled(fixedDelay = 5_000, scheduler = "mediaScheduler")
    public void relayDue() {
        List<UUID> dueIds = outboxRepository.findDueIds(clock.instant(), PageRequest.of(0, BATCH_SIZE));
        for (UUID outboxId : dueIds) {
            processOne(outboxId);
        }
    }

    private void processOne(UUID outboxId) {
        OutboxDispatch dispatch = txTemplate.execute(status -> {
            MediaOutbox outbox = outboxRepository.lock(outboxId).orElse(null);
            Instant now = clock.instant();
            if (outbox == null || outbox.getSentAt() != null
                    || (outbox.getLeaseUntil() != null && now.isBefore(outbox.getLeaseUntil()))) {
                return null;
            }
            MediaJob job = jobRepository.findById(outbox.getJobId()).orElse(null);
            MediaUpload upload = job != null ? uploadRepository.findById(job.getUploadId()).orElse(null) : null;
            if (job == null || upload == null) {
                outbox.setSentAt(now);
                return null;
            }
            UUID lease = UUID.randomUUID();
            outbox.setLeaseToken(lease);
            outbox.setLeaseUntil(now.plus(RELAY_LEASE));
            MediaJobPayload payload = new MediaJobPayload(
                    job.getId(), upload.getId(), upload.getSourceVersion(), upload.getSourceSha256(), PIPELINE_VERSION);
            return new OutboxDispatch(outbox.getId(), job.getId(), lease, MediaRabbitConfiguration.VIDEO_QUEUE, payload);
        });

        if (dispatch == null) {
            return;
        }

        boolean confirmed = publishWithConfirm(dispatch);

        txTemplate.executeWithoutResult(status -> {
            MediaOutbox outbox = outboxRepository.lock(dispatch.outboxId()).orElse(null);
            if (outbox == null || !dispatch.leaseToken().equals(outbox.getLeaseToken())) {
                return;
            }
            Instant now = clock.instant();
            outbox.setLeaseToken(null);
            outbox.setLeaseUntil(null);
            if (confirmed) {
                outbox.setSentAt(now);
                jobRepository.lock(dispatch.jobId()).ifPresent(job -> job.setDispatchedAt(now));
            } else {
                int attempts = outbox.getAttempts() + 1;
                outbox.setAttempts(attempts);
                long delaySec = Math.min(60L, 1L << Math.min(attempts, 6));
                outbox.setNextAttemptAt(now.plusSeconds(delaySec));
            }
        });
    }

    private boolean publishWithConfirm(OutboxDispatch dispatch) {
        try {
            byte[] body = objectMapper.writeValueAsString(dispatch.payload()).getBytes(StandardCharsets.UTF_8);
            MessageProperties props = new MessageProperties();
            props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            props.setMessageId(dispatch.outboxId().toString());
            Message message = new Message(body, props);

            CorrelationData correlation = new CorrelationData(dispatch.outboxId().toString());
            rabbitTemplate.send(MediaRabbitConfiguration.EXCHANGE, dispatch.routingKey(), message, correlation);

            CorrelationData.Confirm confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
            return confirm != null && confirm.isAck() && correlation.getReturned() == null;
        } catch (Exception ex) {
            log.warn("Không thể phát MediaOutbox id={} sang RabbitMQ", dispatch.outboxId(), ex);
            return false;
        }
    }
}
