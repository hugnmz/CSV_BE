package com.chosinhvien.backend.messaging.config;

import com.chosinhvien.backend.common.security.CustomUserDetailsService;
import com.chosinhvien.backend.common.security.JwtTokenProvider;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.common.security.model.VerifiedAccessToken;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class JwtChannelInterceptor implements ChannelInterceptor {

    private static final int MAX_PAYLOAD_BYTES = 64 * 1024;

    private static final Set<String> SEND_DESTINATIONS = Set.of(
            "/app/webrtc.register",
            "/app/webrtc.heartbeat",
            "/app/webrtc.release",
            "/app/webrtc.signal",
            "/app/call.invite",
            "/app/call.accept",
            "/app/call.ice",
            "/app/call.media-state",
            "/app/call.end"
    );

    private static final Set<String> SUBSCRIBE_DESTINATIONS = Set.of(
            "/user/queue/webrtc-signals",
            "/user/queue/call-signals",
            "/user/queue/media-status",
            "/user/queue/chat-sync"
    );

    private final JwtTokenProvider jwtTokenProvider;
    private final CustomUserDetailsService customUserDetailsService;
    private final ChatSocketRegistry sockets;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            throw denied();
        }

        StompCommand command = accessor.getCommand();
        if (command == null) {
            return message;
        }

        if (message.getPayload() instanceof byte[] bytes && bytes.length > MAX_PAYLOAD_BYTES) {
            throw denied();
        }

        if (command == StompCommand.CONNECT) {
            authenticate(accessor);
            return message;
        }

        if (command == StompCommand.DISCONNECT) {
            return message;
        }

        if (!(accessor.getUser() instanceof ChatAuthenticationToken auth)
                || !auth.isAuthenticated()
                || auth.isExpired()) {
            throw denied();
        }

        switch (command) {
            case SEND -> {
                if (accessor.getDestination() == null || !SEND_DESTINATIONS.contains(accessor.getDestination())) {
                    throw denied();
                }
            }

            case SUBSCRIBE -> {
                if (accessor.getDestination() == null
                        || !SUBSCRIBE_DESTINATIONS.contains(accessor.getDestination())) {
                    throw denied();
                }

                String ack = accessor.getFirstNativeHeader("ack");
                if (ack != null && !"auto".equals(ack)) {
                    throw denied();
                }
            }

            case UNSUBSCRIBE -> {
                return message;
            }

            default -> throw denied();
        }

        return message;
    }

    private void authenticate(StompHeaderAccessor accessor) {
        List<String> headers = accessor.getNativeHeader("Authorization");
        if (headers == null || headers.size() != 1) {
            throw denied();
        }

        String header = headers.get(0);
        if (header == null
                || !header.startsWith("Bearer ")
                || header.length() <= 7
                || header.length() > 8192) {
            throw denied();
        }

        try {
            VerifiedAccessToken accessToken = jwtTokenProvider.verifyAccessToken(header.substring(7));
            UserPrincipal userPrincipal = (UserPrincipal) customUserDetailsService.loadUserById(accessToken.userId());

            if (!userPrincipal.isEnabled()
                    || !userPrincipal.isAccountNonLocked()
                    || !userPrincipal.isAccountNonExpired()
                    || !userPrincipal.isCredentialsNonExpired()) {
                throw denied();
            }

            ChatAuthenticationToken authentication = new ChatAuthenticationToken(
                    userPrincipal,
                    accessToken.expiresAt(),
                    accessToken.fingerprint(),
                    accessToken.sessionId()
            );

            sockets.authenticated(accessor.getSessionId(), authentication);
            accessor.setUser(authentication);
        } catch (RuntimeException exception) {
            throw denied();
        }
    }

    private AccessDeniedException denied() {
        return new AccessDeniedException("Chat session or destination is not authorized");
    }
}
