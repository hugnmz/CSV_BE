package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.messaging.config.PeerProperties;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static com.chosinhvien.backend.messaging.peer.PeerProtocol.*;
import static com.chosinhvien.backend.messaging.peer.PeerSessionRegistry.Session;

/**
 * TURN REST credentials.
 *
 * Shared secret không bao giờ trả về frontend.
 * Cache theo owner để không sinh username mới cho từng ICE request.
 */
@Service
@ConditionalOnProperty(
        name = "app.chat.peer.enabled",
        havingValue = "true"
)
public class TurnCredentialService {
    public record Issued(UUID credential, Instant expiry) { }
    public record Abandoned(UUID credential) { }

    private record Cached(
            Instant expiresAt,
            String username,
            String password
    ) {
    }

    private final PeerProperties properties;
    private final PeerSessionRegistry sessions;
    private final PeerLinkService links;
    private final org.springframework.context.ApplicationEventPublisher events;

    private final Map<UUID, Cached> cache =
            new ConcurrentHashMap<>();

    public TurnCredentialService(
            PeerProperties properties,
            PeerSessionRegistry sessions,
            PeerLinkService links,
            org.springframework.context.ApplicationEventPublisher events
    ) {
        this.properties = properties;
        this.sessions = sessions;
        this.links = links;
        this.events = events;
    }

    public Credentials issue(
            Session self,
            LinkAuth auth
    ) {
        sessions.charge(
                self,
                PeerSessionRegistry.Rate.CREDENTIAL
        );

        LinkView link = links.current(self, auth);
        Instant now = Instant.now();

        Cached cached = cache.compute(
                self.id(),
                (ignored, previous) -> {
                    if (previous != null
                            && previous.expiresAt().isAfter(
                            now.plus(
                                    properties.getTurnCredentialTtl()
                                            .dividedBy(2)
                            )
                    )) {
                        return previous;
                    }

                    Instant expiry = now.plus(
                            properties.getTurnCredentialTtl()
                    );

                    String username =
                            expiry.getEpochSecond() + ":" + self.id();

                    return new Cached(
                            expiry,
                            username,
                            password(username)
                    );
                }
        );

        events.publishEvent(new Issued(self.id(), cached.expiresAt()));
        // Chặn kết quả cũ và dọn cache nếu owner/policy đổi trong lúc tính credential.
        try {
            links.current(self, auth);
        } catch (RuntimeException exception) {
            cache.remove(self.id());
            events.publishEvent(new Abandoned(self.id()));
            throw exception;
        }

        return new Credentials(
                link.id(),
                link.generation(),
                link.policyVersion(),
                link.directAllowed() ? "all" : "relay",
                cached.expiresAt().toEpochMilli(),
                List.of(
                        new IceServer(
                                List.copyOf(properties.getTurnUrls()),
                                cached.username(),
                                cached.password()
                        )
                )
        );
    }

    @EventListener
    public void ownerGone(
            PeerSessionRegistry.OwnerGone event
    ) {
        cache.remove(event.session().id());
    }

    private String password(String username) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");

            mac.init(
                    new SecretKeySpec(
                            properties.getTurnSharedSecret()
                                    .getBytes(StandardCharsets.UTF_8),
                            "HmacSHA1"
                    )
            );

            return Base64.getEncoder().encodeToString(
                    mac.doFinal(
                            username.getBytes(StandardCharsets.UTF_8)
                    )
            );
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(
                    "Cannot issue TURN credentials",
                    exception
            );
        }
    }
}
