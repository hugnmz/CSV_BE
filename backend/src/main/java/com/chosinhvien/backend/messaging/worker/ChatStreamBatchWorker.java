package com.chosinhvien.backend.messaging.worker;

import com.chosinhvien.backend.messaging.common.ChatRedisKeys;
import com.chosinhvien.backend.messaging.dto.request.LegacyChatImportRequest;
import com.chosinhvien.backend.messaging.service.LegacyChatImportService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Worker tương thích đọc Redis stream cũ. Chỉ ACK/xóa record sau khi service import commit.
 * Record lỗi vẫn được giữ trong stream để có thể kiểm tra và xử lý lại, tránh mất tin thật.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.durable-enabled", havingValue = "false", matchIfMissing = true)
public class ChatStreamBatchWorker {
    public static final String CONSUMER_GROUP = "chat-storage-group";
    public static final String CONSUMER_NAME = "worker-primary";
    private static final String STREAM = ChatRedisKeys.MESSAGE_STREAM;
    private final StringRedisTemplate redisTemplate;
    private final LegacyChatImportService importService;
    private volatile boolean running = true;
    private Thread worker;

    @PostConstruct
    public void init() {
        worker = Thread.ofVirtual().name("chat-legacy-drain").start(this::poll);
    }
    private void initializeGroup() {
        try {
            redisTemplate.execute((RedisCallback<String>) connection -> connection.streamCommands()
                    .xGroupCreate(STREAM.getBytes(StandardCharsets.UTF_8), CONSUMER_GROUP, ReadOffset.from("0-0"), true));
        } catch (RuntimeException ex) {
            Throwable cause = ex;
            while (cause.getCause() != null) cause = cause.getCause();
            if (cause.getMessage() == null || !cause.getMessage().contains("BUSYGROUP")) throw ex;
        }
    }
    private void poll() {
        boolean initialized = false;
        while (running) {
            try {
                if (!initialized) { initializeGroup(); initialized = true; }
                // Thu hồi record pending đã quá thời gian chờ, kể cả record của consumer cũ.
                // Không chỉ đọc tin mới, vì process có thể đã dừng sau khi nhận nhưng trước khi lưu.
                PendingMessages pending = redisTemplate.opsForStream().pending(STREAM, CONSUMER_GROUP, Range.unbounded(), 100);
                if (pending != null) {
                    for (PendingMessage item : pending) {
                        if (item.getElapsedTimeSinceLastDelivery().compareTo(Duration.ofSeconds(30)) >= 0) {
                            persist(redisTemplate.opsForStream().claim(STREAM, CONSUMER_GROUP, CONSUMER_NAME,
                                    Duration.ofSeconds(30), item.getId()));
                        }
                    }
                }
                persist(redisTemplate.opsForStream().read(Consumer.from(CONSUMER_GROUP, CONSUMER_NAME),
                        StreamReadOptions.empty().count(100).block(Duration.ofMillis(500)),
                        StreamOffset.create(STREAM, ReadOffset.lastConsumed())));
            } catch (RuntimeException ex) {
                log.warn("Legacy chat drain failed; uncommitted records retained ({})", ex.getClass().getSimpleName());
                try { Thread.sleep(1000); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); break; }
            }
        }
    }
    void persist(List<MapRecord<String, Object, Object>> records) {
        if (records == null) return;
        for (MapRecord<String, Object, Object> record : records) {
            try {
                Map<Object, Object> value = record.getValue();
                importService.importMessage(new LegacyChatImportRequest(
                        UUID.fromString((String) value.get("id")), UUID.fromString((String) value.get("convId")),
                        UUID.fromString((String) value.get("senderId")), UUID.fromString((String) value.get("partnerId")),
                        (String) value.get("content"), Long.parseLong((String) value.get("seq")),
                        Instant.parse((String) value.get("createdAt"))));
                // Service import đã trả về nghĩa là transaction lưu các bảng đã hoàn tất.
                // Nếu ACK/delete lỗi sau commit, lần xử lý lại vẫn dùng cùng messageId để chống insert trùng.
                redisTemplate.opsForStream().acknowledge(STREAM, CONSUMER_GROUP, record.getId());
                redisTemplate.opsForStream().delete(STREAM, record.getId());
            } catch (RuntimeException ex) {
                // Kể cả record sai định dạng cũng không tự xóa. Log ID và loại lỗi,
                // không log nội dung chat; người vận hành có thể điều tra/replay record còn lại.
                log.warn("Legacy record {} retained for retry/review ({})", record.getId(), ex.getClass().getSimpleName());
            }
        }
    }
    @PreDestroy
    public void shutdown() throws InterruptedException {
        running = false;
        if (worker != null) worker.join(5000);
        // Chờ worker dừng nhưng không coi shutdown là bằng chứng đã drain hết stream.
        // Record pending còn lại phải được khôi phục ở lần chạy tiếp theo.
    }
}
