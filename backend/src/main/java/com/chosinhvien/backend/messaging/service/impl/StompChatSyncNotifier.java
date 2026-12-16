package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.dto.response.ChatSyncNudgeEvent;
import com.chosinhvien.backend.messaging.service.ChatSyncNotifier;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Đẩy tín hiệu đồng bộ hội thoại qua STOMP /user/queue/chat-sync sau khi batch đã commit DB. */
@Component
@Slf4j
@RequiredArgsConstructor
public class StompChatSyncNotifier implements ChatSyncNotifier {

    public static final String USER_CHAT_SYNC_QUEUE = "/queue/chat-sync";

    private final SimpMessagingTemplate messagingTemplate;

    @Override
    public void notifyAfterCommit(Collection<UUID> recipientAccountIds, ChatSyncNudgeEvent event) {
        if (recipientAccountIds == null || recipientAccountIds.isEmpty() || event == null || event.conversationId() == null) {
            return;
        }
        Set<UUID> targets = new LinkedHashSet<>();
        for (UUID accountId : recipientAccountIds) {
            if (accountId != null) {
                targets.add(accountId);
            }
        }
        if (targets.isEmpty()) {
            return;
        }

        Runnable send = () -> {
            for (UUID accountId : targets) {
                try {
                    messagingTemplate.convertAndSendToUser(accountId.toString(), USER_CHAT_SYNC_QUEUE, event);
                } catch (Exception ex) {
                    log.debug("Không thể đẩy STOMP chat-sync cho user={}: {}", accountId, ex.getMessage());
                }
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
