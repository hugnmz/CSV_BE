package com.chosinhvien.backend.media.worker;

import com.chosinhvien.backend.media.config.MediaRabbitConfiguration;
import com.chosinhvien.backend.media.dto.response.MediaJobPayload;
import com.chosinhvien.backend.media.entity.MediaJob;
import com.chosinhvien.backend.media.entity.MediaOutbox;
import com.chosinhvien.backend.media.entity.MediaUpload;
import com.chosinhvien.backend.media.repository.MediaJobRepository;
import com.chosinhvien.backend.media.repository.MediaOutboxRepository;
import com.chosinhvien.backend.media.repository.MediaUploadRepository;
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
import java.util.concurrent.TimeUnit;

/**
 * Outbox Relay đẩy sự kiện xử lý media từ PostgreSQL sang RabbitMQ.
 * Chỉ đánh dấu sentAt SAU KHI broker xác nhận Publisher Confirm ACK và message không bị trả về (unroutable).
 */
@Component
@Slf4j
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class MediaOutboxRelay {

    private static final int BATCH_SIZE = 20;
    private static final int PIPELINE_VERSION = 1;
    private static final Duration RELAY_LEASE = Duration.ofSeconds(30);

    private final MediaOutboxRepository outboxRepository;
    private final MediaJobRepository jobRepository;
    private final MediaUploadRepository uploadRepository;
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate txTemplate;
    private final Clock clock;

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

    @Scheduled(fixedDelay = 1000, scheduler = "mediaScheduler")
    public void relayDue() {
        List<UUID> dueIds = outboxRepository.findDueIds(clock.instant(), PageRequest.of(0, BATCH_SIZE));
        for (UUID outboxId : dueIds) {
            processOne(outboxId);
        }
    }

    private void processOne(UUID outboxId) {
        // Bước 1: Claim ngắn outbox trong DB để nhiều instance không phát trùng cùng lúc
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
            return new OutboxDispatch(outbox.getId(), job.getId(), lease, outbox.getRoutingKey(), payload);
        });

        if (dispatch == null) {
            return;
        }

        // Bước 2: Phát sang RabbitMQ ngoài transaction DB và đợi Publisher Confirm
        boolean confirmed = publishWithConfirm(dispatch);

        // Bước 3: Cập nhật sentAt nếu broker confirm thành công, ngược lại tăng attempts & backoff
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

            // Chờ xác nhận từ broker tối đa 5 giây; từ chối nếu NACK hoặc bị trả về (unroutable)
            CorrelationData.Confirm confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
            return confirm != null && confirm.isAck() && correlation.getReturned() == null;
        } catch (Exception ex) {
            log.warn("Không thể phát MediaOutbox id={} sang RabbitMQ", dispatch.outboxId(), ex);
            return false;
        }
    }

    private record OutboxDispatch(
            UUID outboxId, UUID jobId, UUID leaseToken, String routingKey, MediaJobPayload payload) {}
}
