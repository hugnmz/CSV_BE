package com.chosinhvien.backend.messaging.call;

import com.chosinhvien.backend.common.http.ApiResponse;
import com.chosinhvien.backend.common.http.ResponseBuilder;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.messaging.call.dto.AcceptCommand;
import com.chosinhvien.backend.messaging.call.dto.CallCredentials;
import com.chosinhvien.backend.messaging.call.dto.CallCredentialsRequest;
import com.chosinhvien.backend.messaging.call.dto.CallEvent;
import com.chosinhvien.backend.messaging.call.dto.EndCommand;
import com.chosinhvien.backend.messaging.call.dto.IceCommand;
import com.chosinhvien.backend.messaging.call.dto.InviteCommand;
import com.chosinhvien.backend.messaging.call.dto.MediaStateCommand;
import com.chosinhvien.backend.messaging.config.ChatAuthenticationToken;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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
@RequestMapping("/api/v1/calls")
@RequiredArgsConstructor
@ConditionalOnProperty(name = {"app.chat.peer.enabled", "app.chat.call.enabled"}, havingValue = "true")
public class CallSignalingController {

    private final CallSessionService callSessions;
    private final ObjectMapper objectMapper;

    @PostMapping("/credentials")
    @PreAuthorize("hasAuthority('CHAT_SEND')")
    public ResponseEntity<ApiResponse<CallCredentials>> credentials(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CallCredentialsRequest request
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ResponseBuilder.ok(callSessions.issueCallerCredentials(principal.getId(), request)).getBody());
    }

    @MessageMapping("/call.invite")
    @SendToUser(value = "/queue/call-signals", broadcast = false)
    public CallEvent invite(
            @Valid InviteCommand command,
            @Header("simpSessionId") String stompId,
            Principal principal
    ) {
        UserPrincipal user = requireAuthenticated(principal);
        return callSessions.invite(user.getId(), user.getFullName(), stompId, command);
    }

    @MessageMapping("/call.accept")
    @SendToUser(value = "/queue/call-signals", broadcast = false)
    public CallEvent accept(
            @Valid AcceptCommand command,
            @Header("simpSessionId") String stompId,
            Principal principal
    ) {
        UserPrincipal user = requireAuthenticated(principal);
        return callSessions.accept(user.getId(), stompId, command);
    }

    @MessageMapping("/call.ice")
    @SendToUser(value = "/queue/call-signals", broadcast = false)
    public CallEvent ice(
            @Valid IceCommand command,
            @Header("simpSessionId") String stompId,
            Principal principal
    ) {
        UserPrincipal user = requireAuthenticated(principal);
        return callSessions.ice(user.getId(), stompId, command);
    }

    @MessageMapping("/call.media-state")
    @SendToUser(value = "/queue/call-signals", broadcast = false)
    public CallEvent mediaState(
            @Valid MediaStateCommand command,
            @Header("simpSessionId") String stompId,
            Principal principal
    ) {
        UserPrincipal user = requireAuthenticated(principal);
        return callSessions.mediaState(user.getId(), stompId, command);
    }

    @MessageMapping("/call.end")
    @SendToUser(value = "/queue/call-signals", broadcast = false)
    public CallEvent end(
            @Valid EndCommand command,
            @Header("simpSessionId") String stompId,
            Principal principal
    ) {
        UserPrincipal user = requireAuthenticated(principal);
        return callSessions.end(user.getId(), stompId, command);
    }

    @MessageExceptionHandler(Exception.class)
    @SendToUser(value = "/queue/call-signals", broadcast = false)
    public CallEvent error(Exception exception, Message<?> message) {
        UUID requestId = null;
        UUID callId = null;
        try {
            if (message.getPayload() instanceof byte[] bytes && bytes.length <= 65536) {
                var node = objectMapper.readTree(bytes);
                if (node.hasNonNull("requestId")) requestId = UUID.fromString(node.get("requestId").asText());
                if (node.hasNonNull("callId")) callId = UUID.fromString(node.get("callId").asText());
            }
        } catch (Exception ignored) {
            requestId = null;
        }
        if (exception instanceof PeerCommandException peer) {
            return CallEvent.error(requestId, callId, peer.getPeerErrorCode(), peer.isRetryable());
        }
        return CallEvent.error(requestId, callId, "CALL_COMMAND_REJECTED", false);
    }

    private UserPrincipal requireAuthenticated(Principal principal) {
        if (!(principal instanceof ChatAuthenticationToken token)
                || !token.isAuthenticated()
                || token.isExpired()
                || token.getAuthorities().stream().noneMatch(a -> "CHAT_SEND".equals(a.getAuthority()))) {
            throw PeerCommandException.forbidden();
        }
        return token.getPrincipal();
    }
}
