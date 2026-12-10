package com.chosinhvien.backend.messaging.config;

import com.chosinhvien.backend.common.security.AccessTokenRevocations;
import com.chosinhvien.backend.common.security.model.AccessTokenRevokedEvent;
import com.chosinhvien.backend.common.security.model.RevocationSnapshot;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.*;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Owns transport handles; auth revocation closes sockets, which tears down peer leases too. */
@Component @RequiredArgsConstructor
public class ChatSocketRegistry {
    private final AccessTokenRevocations revocations;
    private final Map<String, WebSocketSession> sockets = new ConcurrentHashMap<>();
    private final Map<String, ChatAuthenticationToken> authentication = new ConcurrentHashMap<>();

    public WebSocketHandler decorate(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            @Override public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                if (sockets.size() >= 10000) { session.close(CloseStatus.POLICY_VIOLATION); return; }
                sockets.put(session.getId(), session);
                try { super.afterConnectionEstablished(session); }
                catch (Exception exception) { sockets.remove(session.getId()); throw exception; }
            }
            @Override public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                sockets.remove(session.getId()); authentication.remove(session.getId());
                super.afterConnectionClosed(session, status);
            }
        };
    }
    public void authenticated(String id, ChatAuthenticationToken auth) {
        if (id == null || !sockets.containsKey(id)) throw new org.springframework.security.access.AccessDeniedException("Unknown chat transport");
        authentication.put(id, auth);
    }
    public Message<?> outbound(Message<?> message) {
        if (SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) != SimpMessageType.MESSAGE) return message;
        String id = SimpMessageHeaderAccessor.getSessionId(message.getHeaders());
        ChatAuthenticationToken auth = id == null ? null : authentication.get(id);
        return auth != null && auth.isAuthenticated() && !auth.isExpired() ? message : null;
    }
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void revoked(AccessTokenRevokedEvent event) {
        for (var entry : authentication.entrySet()) {
            ChatAuthenticationToken auth = entry.getValue();
            if ((event.fingerprint() != null && event.fingerprint().equals(auth.fingerprint()))
                    || (event.sessionId() != null && event.sessionId().equals(auth.sessionId()))) close(entry.getKey(), auth);
        }
    }
    @Scheduled(fixedDelay = 5000, scheduler = "chatAuthScheduler")
    public void expire() {
        List<Map.Entry<String, ChatAuthenticationToken>> entries = List.copyOf(authentication.entrySet());
        for (int offset = 0; offset < entries.size(); offset += 500) {
            var batch = entries.subList(offset, Math.min(offset + 500, entries.size()));
            RevocationSnapshot snapshot;
            try {
                snapshot = revocations.snapshot(batch.stream().map(e -> e.getValue().fingerprint()).filter(Objects::nonNull).distinct().toList(),
                        batch.stream().map(e -> e.getValue().sessionId()).filter(Objects::nonNull).distinct().toList(),
                        batch.stream().map(e -> e.getValue().getPrincipal().getId()).distinct().toList());
            } catch (RuntimeException unavailable) {
                batch.forEach(entry -> close(entry.getKey(), entry.getValue()));
                continue;
            }
            for (var entry : batch) {
                var auth = entry.getValue();
                if (auth.isExpired() || !auth.isAuthenticated()
                        || snapshot.inactiveAccounts().contains(auth.getPrincipal().getId())
                        || (auth.fingerprint() != null && snapshot.fingerprints().contains(auth.fingerprint()))
                        || (auth.sessionId() != null && snapshot.sessions().contains(auth.sessionId()))) close(entry.getKey(), auth);
            }
        }
    }
    private void close(String id, ChatAuthenticationToken auth) {
        auth.setAuthenticated(false);
        WebSocketSession socket = sockets.get(id);
        if (socket != null) try { socket.close(CloseStatus.POLICY_VIOLATION); } catch (IOException ignored) { }
    }
}
