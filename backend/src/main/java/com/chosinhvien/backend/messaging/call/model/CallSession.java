package com.chosinhvien.backend.messaging.call.model;

import com.chosinhvien.backend.messaging.enums.CallMediaMode;
import com.chosinhvien.backend.messaging.enums.CallSessionState;
import com.chosinhvien.backend.messaging.peer.dto.Ice;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public final class CallSession {

    private final UUID callId;
    private final UUID conversationId;
    private final UUID callerId;
    private final String callerName;
    private final String callerStompId;
    private final UUID calleeId;
    private final CallMediaMode mediaMode;
    private final List<Ice> callerIceBuffer = new ArrayList<>();

    private String calleeStompId;
    private boolean directAllowed;
    private CallSessionState state = CallSessionState.RINGING;
    private Instant connectedAt;
    private ScheduledFuture<?> timer;

    public CallSession(
            UUID callId,
            UUID conversationId,
            UUID callerId,
            String callerName,
            String callerStompId,
            UUID calleeId,
            CallMediaMode mediaMode,
            boolean directAllowed
    ) {
        this.callId = callId;
        this.conversationId = conversationId;
        this.callerId = callerId;
        this.callerName = callerName;
        this.callerStompId = callerStompId;
        this.calleeId = calleeId;
        this.mediaMode = mediaMode;
        this.directAllowed = directAllowed;
    }

    public long durationSeconds() {
        if (connectedAt == null) {
            return 0L;
        }
        return Math.max(0L, Duration.between(connectedAt, Instant.now()).getSeconds());
    }
}
