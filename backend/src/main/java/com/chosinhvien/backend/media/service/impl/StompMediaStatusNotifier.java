package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.dto.response.MediaStatusEvent;
import com.chosinhvien.backend.media.service.MediaStatusNotifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

/** Đẩy sự kiện trạng thái video về trình duyệt qua STOMP /user/queue/media-status sau khi commit DB. */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class StompMediaStatusNotifier implements MediaStatusNotifier {

    public static final String USER_MEDIA_STATUS_QUEUE = "/queue/media-status";

    private final SimpMessagingTemplate messagingTemplate;

    @Override
    public void notifyAfterCommit(UUID ownerId, MediaStatusEvent event) {
        if (ownerId == null || event == null) {
            return;
        }
        Runnable send = () -> {
            try {
                messagingTemplate.convertAndSendToUser(ownerId.toString(), USER_MEDIA_STATUS_QUEUE, event);
            } catch (Exception ex) {
                log.debug("Không thể đẩy STOMP media-status cho user={}: {}", ownerId, ex.getMessage());
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }
}
