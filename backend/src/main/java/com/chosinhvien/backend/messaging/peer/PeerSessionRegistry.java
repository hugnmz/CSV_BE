package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.messaging.config.ChatAuthenticationToken;
import com.chosinhvien.backend.messaging.config.PeerProperties;
import com.chosinhvien.backend.messaging.enums.PeerRateLimitType;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;
import com.chosinhvien.backend.messaging.peer.dto.OwnerView;
import com.chosinhvien.backend.messaging.peer.model.OwnerGoneEvent;
import com.chosinhvien.backend.messaging.peer.model.PeerGroupKey;
import com.chosinhvien.backend.messaging.peer.model.PeerRateCounter;
import com.chosinhvien.backend.messaging.peer.model.PeerSession;
import com.chosinhvien.backend.messaging.peer.model.PeerSessionEntry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Component
@ConditionalOnProperty(name = "app.chat.peer.enabled", havingValue = "true")
public class PeerSessionRegistry {

    private final PeerProperties properties;
    private final ApplicationEventPublisher events;
    private final LongSupplier nanoTime;

    private final AtomicLong generations = new AtomicLong();
    private final Map<UUID, PeerSessionEntry> sessions = new HashMap<>();
    private final Map<PeerGroupKey, UUID> groups = new HashMap<>();
    private final Map<String, UUID> stompSessions = new HashMap<>();
    private final Map<UUID, Integer> accountCounts = new HashMap<>();

    @Autowired
    public PeerSessionRegistry(PeerProperties properties, ApplicationEventPublisher events) {
        this(properties, events, System::nanoTime);
    }

    PeerSessionRegistry(PeerProperties properties, ApplicationEventPublisher events, LongSupplier nanoTime) {
        this.properties = properties;
        this.events = events;
        this.nanoTime = nanoTime;
    }

    public synchronized PeerSession register(
            ChatAuthenticationToken authentication,
            String stompId,
            UUID groupId
    ) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication.isExpired()
                || stompId == null
                || stompId.isBlank()
                || groupId == null) {
            throw PeerCommandException.forbidden();
        }

        UUID accountId = UUID.fromString(authentication.getName());
        PeerGroupKey key = new PeerGroupKey(accountId, groupId);

        UUID boundId = stompSessions.get(stompId);
        if (boundId != null) {
            PeerSessionEntry bound = sessions.get(boundId);
            if (bound != null
                    && live(bound)
                    && bound.getSession().accountId().equals(accountId)
                    && bound.getSession().groupId().equals(groupId)) {
                return bound.getSession();
            }
            throw PeerCommandException.conflict("PEER_OWNER_BUSY");
        }

        UUID existingId = groups.get(key);
        if (existingId != null) {
            PeerSessionEntry existing = sessions.get(existingId);
            if (existing != null && live(existing) && existing.getSession().stompId().equals(stompId)) {
                return existing.getSession();
            }
            throw PeerCommandException.conflict("PEER_OWNER_BUSY");
        }

        if (sessions.size() >= properties.getMaxSessions()
                || accountCounts.getOrDefault(accountId, 0) >= properties.getMaxOwnerGroupsPerAccount()) {
            throw PeerCommandException.rateLimited();
        }

        PeerSession session = new PeerSession(
                UUID.randomUUID(),
                accountId,
                groupId,
                stompId,
                generations.incrementAndGet()
        );

        PeerSessionEntry entry = new PeerSessionEntry(
                session,
                authentication,
                nanoTime.getAsLong() + properties.getOwnerLease().toNanos()
        );

        sessions.put(session.id(), entry);
        stompSessions.put(stompId, session.id());
        groups.put(key, session.id());
        accountCounts.merge(accountId, 1, Integer::sum);

        return session;
    }

    public synchronized PeerSession require(UUID accountId, UUID sessionId, long generation) {
        PeerSessionEntry entry = sessions.get(sessionId);

        if (entry == null
                || !live(entry)
                || !entry.getSession().accountId().equals(accountId)
                || entry.getSession().generation() != generation) {
            throw PeerCommandException.conflict("PEER_OWNER_STALE");
        }

        return entry.getSession();
    }

    public synchronized PeerSession requireStomp(
            UUID accountId,
            String stompId,
            UUID sessionId,
            long generation
    ) {
        PeerSession session = require(accountId, sessionId, generation);

        if (!session.stompId().equals(stompId)) {
            throw PeerCommandException.forbidden();
        }

        return session;
    }

    public synchronized OwnerView heartbeat(PeerSession session) {
        require(session.accountId(), session.id(), session.generation());

        PeerSessionEntry entry = sessions.get(session.id());
        entry.setDeadline(nanoTime.getAsLong() + properties.getOwnerLease().toNanos());

        return view(session);
    }

    public synchronized OwnerView view(PeerSession session) {
        require(session.accountId(), session.id(), session.generation());

        PeerSessionEntry entry = sessions.get(session.id());
        long remainingNanos = Math.max(0L, entry.getDeadline() - nanoTime.getAsLong());

        return new OwnerView(
                session.id(),
                session.generation(),
                Duration.ofNanos(remainingNanos).toMillis(),
                properties.getHeartbeatInterval().toMillis(),
                properties.getMaxPeerLinksPerSession(),
                properties.isDirectEnabled()
        );
    }

    public synchronized PeerSession select(UUID accountId) {
        return sessions.values().stream()
                .filter(this::live)
                .map(PeerSessionEntry::getSession)
                .filter(session -> session.accountId().equals(accountId))
                .max(Comparator.comparingLong(PeerSession::generation))
                .orElseThrow(() -> PeerCommandException.conflict("PEER_UNAVAILABLE"));
    }

    public synchronized void charge(PeerSession session, PeerRateLimitType rate) {
        require(session.accountId(), session.id(), session.generation());

        PeerSessionEntry entry = sessions.get(session.id());
        long now = nanoTime.getAsLong();

        PeerRateCounter counter = entry.getCounters().computeIfAbsent(rate, ignored -> new PeerRateCounter(now));

        if (now - counter.getStartedAt() >= rate.getWindowNanos()) {
            counter.setStartedAt(now);
            counter.setCount(0);
        }

        int nextCount = counter.getCount() + 1;
        counter.setCount(nextCount);

        if (nextCount > rate.getLimit()) {
            throw PeerCommandException.rateLimited();
        }
    }

    public void release(PeerSession session) {
        PeerSession removed;

        synchronized (this) {
            require(session.accountId(), session.id(), session.generation());
            removed = remove(session.id());
        }

        publishGone(removed);
    }

    @EventListener
    public void disconnected(SessionDisconnectEvent event) {
        List<PeerSession> removed = new ArrayList<>();

        synchronized (this) {
            List<UUID> ids = sessions.values().stream()
                    .map(PeerSessionEntry::getSession)
                    .filter(session -> session.stompId().equals(event.getSessionId()))
                    .map(PeerSession::id)
                    .toList();

            for (UUID id : ids) {
                removed.add(remove(id));
            }
        }

        removed.forEach(this::publishGone);
    }

    @Scheduled(fixedDelay = 1000)
    public void expire() {
        List<PeerSession> removed = new ArrayList<>();

        synchronized (this) {
            List<UUID> ids = sessions.values().stream()
                    .filter(entry -> !live(entry))
                    .map(entry -> entry.getSession().id())
                    .toList();

            for (UUID id : ids) {
                removed.add(remove(id));
            }
        }

        removed.forEach(this::publishGone);
    }

    private boolean live(PeerSessionEntry entry) {
        return entry.getAuthentication().isAuthenticated()
                && !entry.getAuthentication().isExpired()
                && entry.getDeadline() - nanoTime.getAsLong() > 0;
    }

    private PeerSession remove(UUID id) {
        PeerSessionEntry removed = sessions.remove(id);
        if (removed == null) {
            return null;
        }

        PeerSession session = removed.getSession();
        stompSessions.remove(session.stompId(), session.id());
        groups.remove(new PeerGroupKey(session.accountId(), session.groupId()), session.id());

        accountCounts.computeIfPresent(
                session.accountId(),
                (ignored, count) -> count <= 1 ? null : count - 1
        );

        return session;
    }

    private void publishGone(PeerSession session) {
        if (session != null) {
            events.publishEvent(new OwnerGoneEvent(session));
        }
    }
}
