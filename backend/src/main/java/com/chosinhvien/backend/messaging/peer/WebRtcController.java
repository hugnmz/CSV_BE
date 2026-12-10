package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.config.ChatAuthenticationToken;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;
import com.chosinhvien.backend.messaging.peer.dto.ConsentCommand;
import com.chosinhvien.backend.messaging.peer.dto.CreateLinkCommand;
import com.chosinhvien.backend.messaging.peer.dto.LinkAuth;
import com.chosinhvien.backend.messaging.peer.dto.LinkView;
import com.chosinhvien.backend.messaging.peer.dto.OwnerCommand;
import com.chosinhvien.backend.messaging.peer.dto.OwnerState;
import com.chosinhvien.backend.messaging.peer.dto.PeerCredentials;
import com.chosinhvien.backend.messaging.peer.dto.PeerEvent;
import com.chosinhvien.backend.messaging.peer.dto.RegisterCommand;
import com.chosinhvien.backend.messaging.peer.dto.SignalCommand;
import com.chosinhvien.backend.messaging.peer.model.PeerSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.Message;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/webrtc")
@ConditionalOnProperty(name = "app.chat.peer.enabled", havingValue = "true")
public class WebRtcController {

    private final PeerSessionRegistry sessions;
    private final PeerLinkService links;
    private final TurnCredentialService credentials;
    private final ObjectMapper objectMapper;

    public WebRtcController(
            PeerSessionRegistry sessions,
            PeerLinkService links,
            TurnCredentialService credentials,
            ObjectMapper objectMapper
    ) {
        this.sessions = sessions;
        this.links = links;
        this.credentials = credentials;
        this.objectMapper = objectMapper;
    }

    @MessageMapping("/webrtc.register")
    @SendToUser(value = "/queue/webrtc-signals", broadcast = false)
    public PeerEvent register(
            @Valid RegisterCommand command,
            @Header("simpSessionId") String stompId,
            Principal principal
    ) {
        ChatAuthenticationToken authentication = authentication(principal);
        PeerSession session = sessions.register(authentication, stompId, command.ownerGroupId());

        return PeerEvent.success("REGISTERED", command.requestId(), state(session));
    }

    @MessageMapping("/webrtc.heartbeat")
    @SendToUser(value = "/queue/webrtc-signals", broadcast = false)
    public PeerEvent heartbeat(
            @Valid OwnerCommand command,
            @Header("simpSessionId") String stompId,
            Principal principal
    ) {
        PeerSession session = stompSession(principal, stompId, command);
        sessions.heartbeat(session);

        return PeerEvent.success("HEARTBEAT", command.requestId(), state(session));
    }

    @MessageMapping("/webrtc.release")
    @SendToUser(value = "/queue/webrtc-signals", broadcast = false)
    public PeerEvent release(
            @Valid OwnerCommand command,
            @Header("simpSessionId") String stompId,
            Principal principal
    ) {
        sessions.release(stompSession(principal, stompId, command));

        return PeerEvent.success("ACK", command.requestId(), null);
    }

    @MessageMapping("/webrtc.signal")
    @SendToUser(value = "/queue/webrtc-signals", broadcast = false)
    public PeerEvent signal(
            @Valid SignalCommand command,
            @Header("simpSessionId") String stompId,
            Principal principal
    ) {
        ChatAuthenticationToken authentication = authentication(principal);
        PeerSession session = sessions.requireStomp(
                authentication.getPrincipal().getId(),
                stompId,
                command.auth().sessionId(),
                command.auth().ownerGeneration()
        );

        links.signal(session, command);

        return PeerEvent.success("ACK", command.requestId(), null);
    }

    @PostMapping("/peer-links")
    @PreAuthorize("hasAuthority('CHAT_SEND')")
    public ResponseEntity<ApiResponse<LinkView>> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateLinkCommand command
    ) {
        PeerSession session = sessions.require(
                principal.getId(),
                command.sessionId(),
                command.ownerGeneration()
        );

        return noStore(links.create(session, command.conversationId()));
    }

    @PostMapping("/credentials")
    @PreAuthorize("hasAuthority('CHAT_SEND')")
    public ResponseEntity<ApiResponse<PeerCredentials>> credentials(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody LinkAuth command
    ) {
        PeerSession session = sessions.require(
                principal.getId(),
                command.sessionId(),
                command.ownerGeneration()
        );

        return noStore(credentials.issue(session, command));
    }

    @PostMapping("/consent")
    @PreAuthorize("hasAuthority('CHAT_SEND')")
    public ResponseEntity<ApiResponse<LinkView>> consent(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ConsentCommand command
    ) {
        PeerSession session = sessions.require(
                principal.getId(),
                command.auth().sessionId(),
                command.auth().ownerGeneration()
        );

        return noStore(links.consent(session, command));
    }

    @MessageExceptionHandler(Exception.class)
    @SendToUser(value = "/queue/webrtc-signals", broadcast = false)
    public PeerEvent error(Exception exception, Message<?> message) {
        UUID requestId = null;

        try {
            if (message.getPayload() instanceof byte[] bytes && bytes.length <= 65536) {
                String id = objectMapper.readTree(bytes).path("requestId").asText();
                requestId = UUID.fromString(id);
            }
        } catch (Exception ignored) {
            requestId = null;
        }

        if (exception instanceof PeerCommandException peer) {
            return PeerEvent.error(requestId, peer.getPeerErrorCode(), peer.isRetryable());
        }

        return PeerEvent.error(requestId, "PEER_COMMAND_REJECTED", false);
    }

    private OwnerState state(PeerSession session) {
        return new OwnerState(sessions.view(session), links.active(session));
    }

    private PeerSession stompSession(Principal principal, String stompId, OwnerCommand command) {
        ChatAuthenticationToken authentication = authentication(principal);

        return sessions.requireStomp(
                authentication.getPrincipal().getId(),
                stompId,
                command.sessionId(),
                command.ownerGeneration()
        );
    }

    private ChatAuthenticationToken authentication(Principal principal) {
        if (!(principal instanceof ChatAuthenticationToken token)
                || !token.isAuthenticated()
                || token.isExpired()
                || token.getAuthorities().stream().noneMatch(authority -> "CHAT_SEND".equals(authority.getAuthority()))) {
            throw PeerCommandException.forbidden();
        }

        return token;
    }

    private <T> ResponseEntity<ApiResponse<T>> noStore(T data) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ResponseBuilder.ok(data).getBody());
    }
}
