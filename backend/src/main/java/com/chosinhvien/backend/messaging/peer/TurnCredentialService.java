package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.messaging.call.dto.CallCredentials;
import com.chosinhvien.backend.messaging.config.PeerProperties;
import com.chosinhvien.backend.messaging.enums.PeerRateLimitType;
import com.chosinhvien.backend.messaging.peer.dto.IceServer;
import com.chosinhvien.backend.messaging.peer.dto.LinkAuth;
import com.chosinhvien.backend.messaging.peer.dto.LinkView;
import com.chosinhvien.backend.messaging.peer.dto.PeerCredentials;
import com.chosinhvien.backend.messaging.peer.model.CachedTurnCredential;
import com.chosinhvien.backend.messaging.peer.model.OwnerGoneEvent;
import com.chosinhvien.backend.messaging.peer.model.PeerSession;
import com.chosinhvien.backend.messaging.peer.model.TurnCredentialAbandonedEvent;
import com.chosinhvien.backend.messaging.peer.model.TurnCredentialIssuedEvent;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "app.chat.peer.enabled", havingValue = "true")
public class TurnCredentialService {

    private final PeerProperties properties;
    private final PeerSessionRegistry sessions;
    private final PeerLinkService links;
    private final ApplicationEventPublisher events;

    private final Map<UUID, CachedTurnCredential> cache = new ConcurrentHashMap<>();
    private final Map<UUID, CachedTurnCredential> callCache = new ConcurrentHashMap<>();

    public TurnCredentialService(
            PeerProperties properties,
            PeerSessionRegistry sessions,
            PeerLinkService links,
            ApplicationEventPublisher events
    ) {
        this.properties = properties;
        this.sessions = sessions;
        this.links = links;
        this.events = events;
    }

    public PeerCredentials issue(PeerSession self, LinkAuth auth) {
        sessions.charge(self, PeerRateLimitType.CREDENTIAL);
        LinkView link = links.current(self, auth);
        CachedTurnCredential cached = computeOrReuse(cache, self.id());

        events.publishEvent(new TurnCredentialIssuedEvent(self.id(), cached.expiresAt()));

        try {
            links.current(self, auth);
        } catch (RuntimeException exception) {
            cache.remove(self.id());
            events.publishEvent(new TurnCredentialAbandonedEvent(self.id()));
            throw exception;
        }

        return new PeerCredentials(
                link.id(),
                link.generation(),
                link.policyVersion(),
                link.directAllowed() ? "all" : "relay",
                cached.expiresAt().toEpochMilli(),
                List.of(new IceServer(List.copyOf(properties.getTurnUrls()), cached.username(), cached.password()))
        );
    }

    public CallCredentials issueForCall(UUID accountId, boolean directAllowed) {
        CachedTurnCredential cached = computeOrReuse(callCache, accountId);

        return new CallCredentials(
                directAllowed ? "all" : "relay",
                cached.expiresAt().toEpochMilli(),
                List.of(new IceServer(List.copyOf(properties.getTurnUrls()), cached.username(), cached.password()))
        );
    }

    @EventListener
    public void ownerGone(OwnerGoneEvent event) {
        cache.remove(event.session().id());
    }

    private CachedTurnCredential computeOrReuse(Map<UUID, CachedTurnCredential> store, UUID key) {
        Instant now = Instant.now();

        return store.compute(key, (ignored, previous) -> {
            if (previous != null
                    && previous.expiresAt().isAfter(now.plus(properties.getTurnCredentialTtl().dividedBy(2)))) {
                return previous;
            }

            Instant expiry = now.plus(properties.getTurnCredentialTtl());
            String username = expiry.getEpochSecond() + ":" + key;

            return new CachedTurnCredential(expiry, username, password(username));
        });
    }

    private String password(String username) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(properties.getTurnSharedSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA1"));

            return Base64.getEncoder().encodeToString(mac.doFinal(username.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Cannot issue TURN credentials", exception);
        }
    }
}
