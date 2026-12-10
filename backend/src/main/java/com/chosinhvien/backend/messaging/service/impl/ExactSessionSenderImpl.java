package com.chosinhvien.backend.messaging.service.impl;

import com.chosinhvien.backend.messaging.enums.SessionSendResult;
import com.chosinhvien.backend.messaging.service.ExactSessionSender;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.DefaultUserDestinationResolver;
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.simp.user.UserDestinationResult;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "app.chat.peer.enabled", havingValue = "true")
public class ExactSessionSenderImpl implements ExactSessionSender {

    public static final String WEBRTC_SIGNAL_QUEUE = "/queue/webrtc-signals";
    public static final String CALL_SIGNAL_QUEUE = "/queue/call-signals";
    private static final Set<String> ALLOWED_QUEUES = Set.of(WEBRTC_SIGNAL_QUEUE, CALL_SIGNAL_QUEUE);

    private final SimpMessagingTemplate messagingTemplate;
    private final SimpUserRegistry userRegistry;
    private final DefaultUserDestinationResolver resolver;

    public ExactSessionSenderImpl(
            SimpMessagingTemplate messagingTemplate,
            SimpUserRegistry userRegistry
    ) {
        this.messagingTemplate = messagingTemplate;
        this.userRegistry = userRegistry;
        this.resolver = new DefaultUserDestinationResolver(userRegistry);
    }

    @Override
    public SessionSendResult send(UUID targetAccountId, String targetStompSessionId, Object payload) {
        return sendToQueue(targetAccountId, targetStompSessionId, WEBRTC_SIGNAL_QUEUE, payload);
    }

    @Override
    public SessionSendResult sendToQueue(
            UUID targetAccountId,
            String targetStompSessionId,
            String queueDestination,
            Object payload
    ) {
        if (targetAccountId == null
                || targetStompSessionId == null
                || targetStompSessionId.isBlank()
                || queueDestination == null
                || !ALLOWED_QUEUES.contains(queueDestination)
                || payload == null) {
            throw new IllegalArgumentException("Invalid exact-session target or queue destination");
        }

        SimpUser user = userRegistry.getUser(targetAccountId.toString());
        if (user == null) {
            return SessionSendResult.TARGET_SESSION_GONE;
        }

        SimpSession session = user.getSession(targetStompSessionId);
        if (session == null) {
            return SessionSendResult.TARGET_SESSION_GONE;
        }

        return deliverToSession(targetStompSessionId, queueDestination, payload);
    }

    @Override
    public int broadcastToAccount(UUID targetAccountId, String queueDestination, Object payload) {
        return broadcastToAccountExcept(targetAccountId, null, queueDestination, payload);
    }

    @Override
    public int broadcastToAccountExcept(
            UUID targetAccountId,
            String excludedStompSessionId,
            String queueDestination,
            Object payload
    ) {
        if (targetAccountId == null
                || queueDestination == null
                || !ALLOWED_QUEUES.contains(queueDestination)
                || payload == null) {
            throw new IllegalArgumentException("Invalid broadcast target or queue destination");
        }

        SimpUser user = userRegistry.getUser(targetAccountId.toString());
        if (user == null) {
            return 0;
        }

        int delivered = 0;

        for (SimpSession session : Set.copyOf(user.getSessions())) {
            String sessionId = session.getId();
            if (excludedStompSessionId != null && excludedStompSessionId.equals(sessionId)) {
                continue;
            }
            if (deliverToSession(sessionId, queueDestination, payload) == SessionSendResult.ACCEPTED) {
                delivered++;
            }
        }

        return delivered;
    }

    private SessionSendResult deliverToSession(String stompSessionId, String queueDestination, Object payload) {
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        accessor.setSessionId(stompSessionId);
        accessor.setDestination("/user/" + stompSessionId + queueDestination);

        Message<byte[]> routingMessage = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
        UserDestinationResult resolved = resolver.resolveDestination(routingMessage);

        if (resolved == null) {
            return SessionSendResult.TARGET_SESSION_GONE;
        }

        Set<String> destinations = resolved.getTargetDestinations();
        if (destinations.size() != 1) {
            throw new IllegalStateException("Exact-session resolution must produce one destination");
        }

        String destination = destinations.iterator().next();

        try {
            messagingTemplate.convertAndSend(destination, payload);
            return SessionSendResult.ACCEPTED;
        } catch (MessagingException ex) {
            return SessionSendResult.TARGET_SESSION_GONE;
        }
    }
}
