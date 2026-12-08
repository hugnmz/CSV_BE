package com.chosinhvien.backend.messaging.worker;

import com.chosinhvien.backend.messaging.service.ChatEventDispatchService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.chat.durable-enabled", havingValue = "true")
public class ChatOutboxWorker {
    private final ChatEventDispatchService dispatchService;

    @Scheduled(fixedDelayString = "${app.chat.outbox-delay-ms:500}", scheduler = "chatOutboxScheduler")
    public void dispatch() {
        // Worker chỉ lên lịch; transaction, retry và thao tác database nằm ở service/repository.
        // Scheduler riêng giúp batch phát sự kiện không chiếm luồng heartbeat WebSocket.
        try {
            dispatchService.dispatchBatch();
        } catch (RuntimeException ex) {
            log.warn("Chat dispatcher unavailable ({})", ex.getClass().getSimpleName());
        }
    }
}
