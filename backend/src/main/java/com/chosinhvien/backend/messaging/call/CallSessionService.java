package com.chosinhvien.backend.messaging.call;

import static com.chosinhvien.backend.messaging.service.impl.ExactSessionSenderImpl.CALL_SIGNAL_QUEUE;

import com.chosinhvien.backend.messaging.call.dto.AcceptCommand;
import com.chosinhvien.backend.messaging.call.dto.AcceptedPayload;
import com.chosinhvien.backend.messaging.call.dto.CallCredentials;
import com.chosinhvien.backend.messaging.call.dto.CallCredentialsRequest;
import com.chosinhvien.backend.messaging.call.dto.CallEvent;
import com.chosinhvien.backend.messaging.call.dto.CallSummaryPayload;
import com.chosinhvien.backend.messaging.call.dto.EndCommand;
import com.chosinhvien.backend.messaging.call.dto.EndedPayload;
import com.chosinhvien.backend.messaging.call.dto.GlareLosePayload;
import com.chosinhvien.backend.messaging.call.dto.IceCommand;
import com.chosinhvien.backend.messaging.call.dto.IceForwardPayload;
import com.chosinhvien.backend.messaging.call.dto.IncomingCallPayload;
import com.chosinhvien.backend.messaging.call.dto.InviteCommand;
import com.chosinhvien.backend.messaging.call.dto.MediaStateCommand;
import com.chosinhvien.backend.messaging.call.dto.MediaStatePayload;
import com.chosinhvien.backend.messaging.call.dto.RingingPayload;
import com.chosinhvien.backend.messaging.call.model.CallRateWindow;
import com.chosinhvien.backend.messaging.call.model.CallSession;
import com.chosinhvien.backend.messaging.config.CallProperties;
import com.chosinhvien.backend.messaging.enums.CallEndReason;
import com.chosinhvien.backend.messaging.enums.CallSessionState;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;
import com.chosinhvien.backend.messaging.peer.TurnCredentialService;
import com.chosinhvien.backend.messaging.peer.dto.Ice;
import com.chosinhvien.backend.messaging.service.ConversationAccessCache;
import com.chosinhvien.backend.messaging.service.ExactSessionSender;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Service
@ConditionalOnProperty(name = {"app.chat.peer.enabled", "app.chat.call.enabled"}, havingValue = "true")
public class CallSessionService {

    private final Object monitor = new Object();
    private final Map<UUID, CallSession> calls = new HashMap<>();
    private final Map<UUID, UUID> conversationCalls = new HashMap<>();
    private final Map<UUID, UUID> accountCalls = new HashMap<>();
    private final Map<String, UUID> stompCalls = new HashMap<>();
    private final Map<UUID, CallRateWindow> inviteRates = new HashMap<>();

    private final CallProperties properties;
    private final ConversationAccessCache accessCache;
    private final CallSignalPolicy policy;
    private final TurnCredentialService turnCredentials;
    private final ExactSessionSender sender;
    private final SimpUserRegistry userRegistry;
    private final CallHistoryRecorder historyRecorder;
    private final TaskScheduler scheduler;

    public CallSessionService(
            CallProperties properties,
            ConversationAccessCache accessCache,
            CallSignalPolicy policy,
            TurnCredentialService turnCredentials,
            ExactSessionSender sender,
            SimpUserRegistry userRegistry,
            CallHistoryRecorder historyRecorder,
            @Qualifier("callSessionScheduler") TaskScheduler scheduler
    ) {
        this.properties = properties;
        this.accessCache = accessCache;
        this.policy = policy;
        this.turnCredentials = turnCredentials;
        this.sender = sender;
        this.userRegistry = userRegistry;
        this.historyRecorder = historyRecorder;
        this.scheduler = scheduler;
    }

    public CallCredentials issueCallerCredentials(UUID callerId, CallCredentialsRequest request) {
        accessCache.verifyAndGetPartner(callerId, request.conversationId());
        boolean directAllowed = properties.isDirectDefault() && !request.relayOnly();

        return turnCredentials.issueForCall(callerId, directAllowed);
    }

    public CallEvent invite(UUID callerId, String callerName, String callerStompId, InviteCommand command) {
        UUID calleeId = accessCache.verifyAndGetPartner(callerId, command.conversationId());
        boolean directAllowed = properties.isDirectDefault() && !command.relayOnly();
        String sanitizedOffer = policy.sdp(command.sdpOffer(), command.mediaMode(), directAllowed);

        CallSession created;
        UUID glareWinningId = null;
        CallEndReason immediateEnd = null;

        synchronized (monitor) {
            chargeInviteRate(callerId);

            UUID existingConvCallId = conversationCalls.get(command.conversationId());
            if (existingConvCallId != null) {
                CallSession existing = calls.get(existingConvCallId);
                if (existing != null
                        && existing.getState() == CallSessionState.RINGING
                        && existing.getCallerId().equals(calleeId)
                        && existing.getCalleeId().equals(callerId)) {
                    glareWinningId = existing.getCallId();
                } else {
                    immediateEnd = CallEndReason.BUSY;
                }
            } else if (accountCalls.containsKey(callerId) || accountCalls.containsKey(calleeId)) {
                immediateEnd = CallEndReason.BUSY;
            } else if (calls.size() >= properties.getMaxConcurrentCalls()) {
                throw PeerCommandException.rateLimited();
            }

            if (glareWinningId != null) {
                return CallEvent.success(
                        "GLARE_LOSE",
                        command.requestId(),
                        command.callId(),
                        new GlareLosePayload(command.callId(), glareWinningId, command.conversationId())
                );
            }

            if (immediateEnd != null) {
                CallSummaryPayload summary = historyRecorder.record(
                        command.callId(),
                        command.conversationId(),
                        callerId,
                        callerName,
                        command.mediaMode(),
                        immediateEnd,
                        0L
                );

                return CallEvent.success(
                        "ENDED",
                        command.requestId(),
                        command.callId(),
                        new EndedPayload(command.callId(), command.conversationId(), immediateEnd, 0L, summary)
                );
            }

            SimpUser calleeUser = userRegistry.getUser(calleeId.toString());
            if (calleeUser == null || calleeUser.getSessions().isEmpty()) {
                CallSummaryPayload summary = historyRecorder.record(
                        command.callId(),
                        command.conversationId(),
                        callerId,
                        callerName,
                        command.mediaMode(),
                        CallEndReason.PEER_OFFLINE,
                        0L
                );

                return CallEvent.success(
                        "ENDED",
                        command.requestId(),
                        command.callId(),
                        new EndedPayload(command.callId(), command.conversationId(), CallEndReason.PEER_OFFLINE, 0L, summary)
                );
            }

            created = new CallSession(
                    command.callId(),
                    command.conversationId(),
                    callerId,
                    callerName,
                    callerStompId,
                    calleeId,
                    command.mediaMode(),
                    directAllowed
            );
            registerSession(created);
            created.setTimer(scheduler.schedule(
                    () -> handleTimeout(created.getCallId()),
                    Instant.now().plus(properties.getRingingTimeout())
            ));
        }

        CallCredentials calleeCreds = turnCredentials.issueForCall(calleeId, directAllowed);
        IncomingCallPayload incoming = new IncomingCallPayload(
                created.getCallId(),
                created.getConversationId(),
                callerId,
                callerName,
                created.getMediaMode(),
                created.isDirectAllowed(),
                sanitizedOffer,
                calleeCreds
        );

        int delivered = sender.broadcastToAccount(
                calleeId,
                CALL_SIGNAL_QUEUE,
                CallEvent.success("INCOMING_CALL", null, created.getCallId(), incoming)
        );
        if (delivered == 0) {
            CallSummaryPayload summary = terminate(created.getCallId(), CallEndReason.PEER_OFFLINE, null);
            return CallEvent.success(
                    "ENDED",
                    command.requestId(),
                    created.getCallId(),
                    new EndedPayload(created.getCallId(), created.getConversationId(), CallEndReason.PEER_OFFLINE, 0L, summary)
            );
        }

        return CallEvent.success(
                "RINGING",
                command.requestId(),
                created.getCallId(),
                new RingingPayload(created.getCallId(), created.getConversationId(), created.isDirectAllowed())
        );
    }

    public CallEvent accept(UUID calleeId, String calleeStompId, AcceptCommand command) {
        UUID callerId;
        String callerStompId;
        UUID conversationId;
        boolean directAllowed;
        String sanitizedAnswer;

        synchronized (monitor) {
            CallSession session = calls.get(command.callId());
            if (session == null
                    || session.getState() != CallSessionState.RINGING
                    || !session.getCalleeId().equals(calleeId)) {
                throw PeerCommandException.conflict("CALL_NOT_RINGING");
            }

            directAllowed = session.isDirectAllowed() && !command.relayOnly();
            sanitizedAnswer = policy.sdp(command.sdpAnswer(), session.getMediaMode(), directAllowed);

            if (session.getTimer() != null) {
                session.getTimer().cancel(false);
            }

            session.setDirectAllowed(directAllowed);
            session.setCalleeStompId(calleeStompId);
            session.setState(CallSessionState.ACTIVE);
            session.setConnectedAt(Instant.now());
            stompCalls.put(calleeStompId, session.getCallId());

            session.setTimer(scheduler.schedule(
                    () -> handleMaxDuration(session.getCallId()),
                    Instant.now().plus(properties.getMaxDuration())
            ));

            callerId = session.getCallerId();
            callerStompId = session.getCallerStompId();
            conversationId = session.getConversationId();
        }

        sender.broadcastToAccountExcept(
                calleeId,
                calleeStompId,
                CALL_SIGNAL_QUEUE,
                CallEvent.success(
                        "ACCEPTED_ELSEWHERE",
                        null,
                        command.callId(),
                        new EndedPayload(command.callId(), conversationId, CallEndReason.ACCEPTED_ELSEWHERE, 0L, null)
                )
        );

        sender.sendToQueue(
                callerId,
                callerStompId,
                CALL_SIGNAL_QUEUE,
                CallEvent.success(
                        "ACCEPTED",
                        null,
                        command.callId(),
                        new AcceptedPayload(command.callId(), conversationId, directAllowed, sanitizedAnswer)
                )
        );

        return CallEvent.success(
                "ACK",
                command.requestId(),
                command.callId(),
                new AcceptedPayload(command.callId(), conversationId, directAllowed, null)
        );
    }

    public CallEvent ice(UUID senderId, String senderStompId, IceCommand command) {
        UUID targetAccountId;
        String targetStompId = null;
        boolean broadcastCallee = false;
        Ice sanitized;

        synchronized (monitor) {
            CallSession session = calls.get(command.callId());
            if (session == null) {
                throw PeerCommandException.conflict("CALL_NOT_FOUND");
            }

            boolean isCaller = session.getCallerId().equals(senderId)
                    && session.getCallerStompId().equals(senderStompId);
            boolean isCallee = session.getCalleeId().equals(senderId);

            if (!isCaller && !isCallee) {
                throw PeerCommandException.forbidden();
            }

            if (session.getState() == CallSessionState.RINGING) {
                if (!isCaller) {
                    throw PeerCommandException.invalid("CALL_ICE_FORBIDDEN_BEFORE_ACCEPT");
                }

                sanitized = policy.ice(command.ice(), session.isDirectAllowed());
                if (session.getCallerIceBuffer().size() < 32) {
                    session.getCallerIceBuffer().add(sanitized);
                }

                targetAccountId = session.getCalleeId();
                broadcastCallee = true;
            } else {
                if (isCallee && !senderStompId.equals(session.getCalleeStompId())) {
                    throw PeerCommandException.forbidden();
                }

                sanitized = policy.ice(command.ice(), session.isDirectAllowed());
                if (isCaller) {
                    targetAccountId = session.getCalleeId();
                    targetStompId = session.getCalleeStompId();
                } else {
                    targetAccountId = session.getCallerId();
                    targetStompId = session.getCallerStompId();
                }
            }
        }

        CallEvent forward = CallEvent.success(
                "ICE",
                null,
                command.callId(),
                new IceForwardPayload(command.callId(), sanitized)
        );

        if (broadcastCallee) {
            sender.broadcastToAccount(targetAccountId, CALL_SIGNAL_QUEUE, forward);
        } else if (targetStompId != null) {
            sender.sendToQueue(targetAccountId, targetStompId, CALL_SIGNAL_QUEUE, forward);
        }

        return CallEvent.success("ACK", command.requestId(), command.callId(), null);
    }

    public CallEvent mediaState(UUID senderId, String senderStompId, MediaStateCommand command) {
        UUID targetAccountId;
        String targetStompId;

        synchronized (monitor) {
            CallSession session = calls.get(command.callId());
            if (session == null || session.getState() != CallSessionState.ACTIVE) {
                throw PeerCommandException.conflict("CALL_NOT_ACTIVE");
            }

            if (session.getCallerId().equals(senderId) && session.getCallerStompId().equals(senderStompId)) {
                targetAccountId = session.getCalleeId();
                targetStompId = session.getCalleeStompId();
            } else if (session.getCalleeId().equals(senderId) && senderStompId.equals(session.getCalleeStompId())) {
                targetAccountId = session.getCallerId();
                targetStompId = session.getCallerStompId();
            } else {
                throw PeerCommandException.forbidden();
            }
        }

        sender.sendToQueue(
                targetAccountId,
                targetStompId,
                CALL_SIGNAL_QUEUE,
                CallEvent.success(
                        "MEDIA_STATE",
                        null,
                        command.callId(),
                        new MediaStatePayload(command.callId(), senderId, command.audioEnabled(), command.videoEnabled())
                )
        );

        return CallEvent.success("ACK", command.requestId(), command.callId(), null);
    }

    public CallEvent end(UUID senderId, String senderStompId, EndCommand command) {
        CallEndReason resolvedReason;
        UUID conversationId;
        long durationSeconds;

        synchronized (monitor) {
            CallSession session = calls.get(command.callId());
            if (session == null) {
                return CallEvent.success("ACK", command.requestId(), command.callId(), null);
            }

            boolean isCaller = session.getCallerId().equals(senderId);
            boolean isCallee = session.getCalleeId().equals(senderId);
            if (!isCaller && !isCallee) {
                throw PeerCommandException.forbidden();
            }

            if (session.getState() == CallSessionState.ACTIVE) {
                resolvedReason = CallEndReason.COMPLETED;
            } else {
                resolvedReason = isCaller ? CallEndReason.CANCELLED : CallEndReason.REJECTED;
            }

            conversationId = session.getConversationId();
            durationSeconds = session.durationSeconds();
        }

        CallSummaryPayload summary = terminate(command.callId(), resolvedReason, senderStompId);

        return CallEvent.success(
                "ENDED",
                command.requestId(),
                command.callId(),
                new EndedPayload(command.callId(), conversationId, resolvedReason, durationSeconds, summary)
        );
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        String stompId = event.getSessionId();
        if (stompId == null || stompId.isBlank()) {
            return;
        }

        UUID callId;
        synchronized (monitor) {
            callId = stompCalls.get(stompId);
        }

        if (callId != null) {
            terminate(callId, CallEndReason.DISCONNECTED, stompId);
        }
    }

    private void registerSession(CallSession created) {
        calls.put(created.getCallId(), created);
        conversationCalls.put(created.getConversationId(), created.getCallId());
        accountCalls.put(created.getCallerId(), created.getCallId());
        accountCalls.put(created.getCalleeId(), created.getCallId());
        stompCalls.put(created.getCallerStompId(), created.getCallId());
    }

    private void handleTimeout(UUID callId) {
        synchronized (monitor) {
            CallSession session = calls.get(callId);
            if (session == null || session.getState() != CallSessionState.RINGING) {
                return;
            }
        }

        terminate(callId, CallEndReason.TIMEOUT, null);
    }

    private void handleMaxDuration(UUID callId) {
        synchronized (monitor) {
            CallSession session = calls.get(callId);
            if (session == null || session.getState() != CallSessionState.ACTIVE) {
                return;
            }
        }

        terminate(callId, CallEndReason.COMPLETED, null);
    }

    private CallSummaryPayload terminate(UUID callId, CallEndReason reason, String originStompId) {
        CallSession removed;
        long duration;

        synchronized (monitor) {
            removed = calls.remove(callId);
            if (removed == null) {
                return null;
            }

            if (removed.getTimer() != null) {
                removed.getTimer().cancel(false);
            }

            conversationCalls.remove(removed.getConversationId(), callId);
            accountCalls.remove(removed.getCallerId(), callId);
            accountCalls.remove(removed.getCalleeId(), callId);
            stompCalls.remove(removed.getCallerStompId(), callId);

            if (removed.getCalleeStompId() != null) {
                stompCalls.remove(removed.getCalleeStompId(), callId);
            }

            duration = removed.durationSeconds();
        }

        CallSummaryPayload summary = historyRecorder.record(
                removed.getCallId(),
                removed.getConversationId(),
                removed.getCallerId(),
                removed.getCallerName(),
                removed.getMediaMode(),
                reason,
                duration
        );

        CallEvent endedEvent = CallEvent.success(
                "ENDED",
                null,
                removed.getCallId(),
                new EndedPayload(removed.getCallId(), removed.getConversationId(), reason, duration, summary)
        );

        if (!removed.getCallerStompId().equals(originStompId)) {
            sender.sendToQueue(removed.getCallerId(), removed.getCallerStompId(), CALL_SIGNAL_QUEUE, endedEvent);
        }

        if (removed.getCalleeStompId() != null) {
            if (!removed.getCalleeStompId().equals(originStompId)) {
                sender.sendToQueue(removed.getCalleeId(), removed.getCalleeStompId(), CALL_SIGNAL_QUEUE, endedEvent);
            }
        } else {
            sender.broadcastToAccountExcept(removed.getCalleeId(), originStompId, CALL_SIGNAL_QUEUE, endedEvent);
        }

        return summary;
    }

    private void chargeInviteRate(UUID callerId) {
        long now = System.nanoTime();
        long windowNanos = Duration.ofMinutes(1).toNanos();
        CallRateWindow window = inviteRates.computeIfAbsent(callerId, ignored -> new CallRateWindow(now));

        if (now - window.getStartedAtNanos() >= windowNanos) {
            window.setStartedAtNanos(now);
            window.setCount(0);
        }

        if (window.getCount() >= properties.getInvitesPerMinute()) {
            throw PeerCommandException.rateLimited();
        }

        window.setCount(window.getCount() + 1);
    }
}
