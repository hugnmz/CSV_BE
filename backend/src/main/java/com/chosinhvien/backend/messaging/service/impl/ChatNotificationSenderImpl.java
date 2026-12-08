package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.service.ChatNotificationSender;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.*;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.stereotype.Service;
import java.util.Set;
import java.util.UUID;

/** Simple-broker adapter: a fresh one-target message per session avoids shared mutable headers. */
@Service @RequiredArgsConstructor
public class ChatNotificationSenderImpl implements ChatNotificationSender {
    private final SimpMessagingTemplate messaging;
    private final SimpUserRegistry users;
    @Override public void send(UUID account, String destination, Object payload) {
        if (!Set.of("/queue/messages", "/queue/receipts").contains(destination)) throw new IllegalArgumentException("Invalid chat destination");
        var user = users.getUser(account.toString());
        if (user == null) return;
        for (var session : Set.copyOf(user.getSessions())) {
            SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
            headers.setSessionId(session.getId());
            // Outbox payload is already JSON text; preserve its bytes instead of serializing it as a JSON string.
            headers.setContentType(payload instanceof String ? MediaType.TEXT_PLAIN : MediaType.APPLICATION_JSON);
            headers.setLeaveMutable(true);
            // Username == sessionId selects exactly this target even if it disconnects during resolution.
            messaging.convertAndSendToUser(session.getId(), destination, payload, headers.getMessageHeaders());
        }
    }
}
