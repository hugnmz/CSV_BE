package com.chosinhvien.backend.messaging.worker;

import com.chosinhvien.backend.messaging.service.impl.ChatAttachmentProcessor;
import com.chosinhvien.backend.messaging.service.impl.ChatAttachmentOrphanCleaner;
import com.chosinhvien.backend.messaging.repository.ChatAttachmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Instant;

/** A bounded batch, one dedicated worker thread, and recoverable database leases. */
@Component @RequiredArgsConstructor @Slf4j
@ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
public class ChatAttachmentWorker {
    private final ChatAttachmentRepository repository;
    private final ChatAttachmentProcessor processor;
    private final ChatAttachmentOrphanCleaner orphans;
    @Scheduled(fixedDelay = 3000, scheduler = "chatAttachmentScheduler")
    public void tick() {
        orphans.drain();
        for (var id : repository.work(Instant.now(), PageRequest.of(0, 4))) {
            try { processor.process(id); }
            catch (RuntimeException exception) { log.warn("Private attachment {} deferred", id); }
        }
    }
}
