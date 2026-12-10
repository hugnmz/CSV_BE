package com.chosinhvien.backend.messaging.call;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.chosinhvien.backend.messaging.call.dto.AcceptCommand;
import com.chosinhvien.backend.messaging.call.dto.CallCredentials;
import com.chosinhvien.backend.messaging.call.dto.CallEvent;
import com.chosinhvien.backend.messaging.call.dto.EndCommand;
import com.chosinhvien.backend.messaging.call.dto.GlareLosePayload;
import com.chosinhvien.backend.messaging.call.dto.IceCommand;
import com.chosinhvien.backend.messaging.call.dto.InviteCommand;
import com.chosinhvien.backend.messaging.config.CallProperties;
import com.chosinhvien.backend.messaging.enums.CallEndReason;
import com.chosinhvien.backend.messaging.enums.CallMediaMode;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;
import com.chosinhvien.backend.messaging.peer.TurnCredentialService;
import com.chosinhvien.backend.messaging.peer.dto.Ice;
import com.chosinhvien.backend.messaging.service.ConversationAccessCache;
import com.chosinhvien.backend.messaging.service.ExactSessionSender;
import com.chosinhvien.backend.messaging.service.impl.ExactSessionSenderImpl;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ScheduledFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.scheduling.TaskScheduler;

@ExtendWith(MockitoExtension.class)
class CallSessionServiceTest {

    private static final String VALID_VIDEO_SDP = String.join("\r\n",
            "v=0",
            "o=- 1 2 IN IP4 127.0.0.1",
            "s=-",
            "t=0 0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111",
            "c=IN IP4 127.0.0.1",
            "a=fingerprint:sha-256 AA:BB",
            "m=video 9 UDP/TLS/RTP/SAVPF 96",
            "c=IN IP4 127.0.0.1"
    );

    @Mock
    private ConversationAccessCache accessCache;

    @Mock
    private TurnCredentialService turnCredentials;

    @Mock
    private ExactSessionSender sender;

    @Mock
    private SimpUserRegistry userRegistry;

    @Mock
    private CallHistoryRecorder historyRecorder;

    @Mock
    private TaskScheduler scheduler;

    private CallSessionService service;

    @BeforeEach
    void setUp() {
        CallProperties properties = new CallProperties();
        properties.setEnabled(true);
        properties.setDirectDefault(true);
        service = new CallSessionService(
                properties,
                accessCache,
                new CallSignalPolicy(),
                turnCredentials,
                sender,
                userRegistry,
                historyRecorder,
                scheduler
        );
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void enforcesAntiIpLeakGateAndMultiTabAcceptAndGlareResolution() {
        UUID callerId = UUID.randomUUID();
        UUID calleeId = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        UUID callId1 = UUID.randomUUID();
        UUID callId2 = UUID.randomUUID();

        when(accessCache.verifyAndGetPartner(callerId, conversationId)).thenReturn(calleeId);
        when(accessCache.verifyAndGetPartner(calleeId, conversationId)).thenReturn(callerId);

        SimpUser calleeUser = mock(SimpUser.class);
        when(calleeUser.getSessions()).thenReturn(Set.of(mock(SimpSession.class)));
        when(userRegistry.getUser(calleeId.toString())).thenReturn(calleeUser);
        when(turnCredentials.issueForCall(eq(calleeId), anyBoolean()))
                .thenReturn(new CallCredentials("all", Instant.now().plusSeconds(600).toEpochMilli(), List.of()));
        when(sender.broadcastToAccount(eq(calleeId), eq(ExactSessionSenderImpl.CALL_SIGNAL_QUEUE), any()))
                .thenReturn(2);
        when(scheduler.schedule(any(Runnable.class), any(Instant.class)))
                .thenReturn((ScheduledFuture) mock(ScheduledFuture.class));

        CallEvent ringing = service.invite(
                callerId,
                "User A",
                "stomp-a1",
                new InviteCommand(UUID.randomUUID(), callId1, conversationId, CallMediaMode.VIDEO, false, VALID_VIDEO_SDP)
        );
        assertThat(ringing.type()).isEqualTo("RINGING");

        CallEvent glare = service.invite(
                calleeId,
                "User B",
                "stomp-b1",
                new InviteCommand(UUID.randomUUID(), callId2, conversationId, CallMediaMode.VIDEO, false, VALID_VIDEO_SDP)
        );
        assertThat(glare.type()).isEqualTo("GLARE_LOSE");
        assertThat(((GlareLosePayload) glare.payload()).winningCallId()).isEqualTo(callId1);

        Ice calleeIce = new Ice("candidate:1 1 udp 2122260223 192.168.1.5 50000 typ host", "0", 0, "u");
        assertThatThrownBy(() -> service.ice(calleeId, "stomp-b1", new IceCommand(UUID.randomUUID(), callId1, calleeIce)))
                .isInstanceOf(PeerCommandException.class)
                .extracting("peerErrorCode")
                .isEqualTo("CALL_ICE_FORBIDDEN_BEFORE_ACCEPT");

        CallEvent acceptAck = service.accept(
                calleeId,
                "stomp-b1",
                new AcceptCommand(UUID.randomUUID(), callId1, false, VALID_VIDEO_SDP)
        );
        assertThat(acceptAck.type()).isEqualTo("ACK");

        verify(sender).broadcastToAccountExcept(
                eq(calleeId),
                eq("stomp-b1"),
                eq(ExactSessionSenderImpl.CALL_SIGNAL_QUEUE),
                any()
        );
        verify(sender).sendToQueue(
                eq(callerId),
                eq("stomp-a1"),
                eq(ExactSessionSenderImpl.CALL_SIGNAL_QUEUE),
                any()
        );

        CallEvent endEvent = service.end(callerId, "stomp-a1", new EndCommand(UUID.randomUUID(), callId1, CallEndReason.COMPLETED));
        assertThat(endEvent.type()).isEqualTo("ENDED");
        verify(historyRecorder).record(
                eq(callId1),
                eq(conversationId),
                eq(callerId),
                eq("User A"),
                eq(CallMediaMode.VIDEO),
                eq(CallEndReason.COMPLETED),
                any(Long.class)
        );
    }
}
