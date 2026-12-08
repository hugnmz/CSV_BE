package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.messaging.config.ChatAuthenticationToken;
import com.chosinhvien.backend.messaging.config.PeerProperties;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import static com.chosinhvien.backend.messaging.peer.PeerProtocol.OwnerView;
@Component
@ConditionalOnProperty(
        name = "app.chat.peer.enabled",
        havingValue = "true"
)
public class PeerSessionRegistry {

    public record Session(
            UUID id,
            UUID accountId,
            UUID groupId,
            String stompId,
            long generation
    ) {
    }

    public record OwnerGone(Session session) {
    }

    public enum Rate {
        SIGNAL(90, Duration.ofSeconds(1)),
        LINK(12, Duration.ofMinutes(1)),
        CREDENTIAL(12, Duration.ofMinutes(1));

        private final int limit;
        private final long windowNanos;

        Rate(int limit, Duration window) {
            this.limit = limit;
            this.windowNanos = window.toNanos();
        }
    }

    private record GroupKey(UUID accountId, UUID groupId) {
    }

    private static final class Counter {
        private long startedAt;
        private int count;

        private Counter(long startedAt) {
            this.startedAt = startedAt;
        }
    }

    private static final class Entry {
        private final Session session;
        private final ChatAuthenticationToken authentication;
        private final Map<Rate, Counter> counters =
                new EnumMap<>(Rate.class);

        private long deadline;

        private Entry(
                Session session,
                ChatAuthenticationToken authentication,
                long deadline
        ) {
            this.session = session;
            this.authentication = authentication;
            this.deadline = deadline;
        }
    }


    private final PeerProperties properties;
    private final ApplicationEventPublisher events;
    private final LongSupplier nanoTime;

    private final AtomicLong generations = new AtomicLong();
    private final Map<UUID, Entry> sessions = new HashMap<>();
    private final Map<GroupKey, UUID> groups = new HashMap<>();
    private final Map<String, UUID> stompSessions = new HashMap<>();
    private final Map<UUID, Integer> accountCounts = new HashMap<>();



    @Autowired
    public PeerSessionRegistry(
            PeerProperties properties,
            ApplicationEventPublisher events
    ) {
        this(properties, events, System::nanoTime);
    }

    PeerSessionRegistry(
            PeerProperties properties,
            ApplicationEventPublisher events,
            LongSupplier nanoTime
    ) {
        this.properties = properties;
        this.events = events;
        this.nanoTime = nanoTime;
    }


    public synchronized Session register(ChatAuthenticationToken authentication,
                                         String stompId,
                                         UUID groupId){
        if(authentication == null || !authentication.isAuthenticated() || authentication.isExpired()
                || stompId == null || stompId.isBlank() || groupId == null){
            throw PeerCommandException.forbidden();
        }

        UUID accountId = UUID.fromString(authentication.getName());
        GroupKey key = new GroupKey(accountId, groupId);

        // Một kết nối STOMP không được tự đăng ký nhiều owner group.
        UUID boundId = stompSessions.get(stompId);
        if (boundId != null) {
            Entry bound = sessions.get(boundId);
            if (bound != null && live(bound) && bound.session.accountId().equals(accountId)
                    && bound.session.groupId().equals(groupId)) {
                return bound.session;
            }
            throw PeerCommandException.conflict("PEER_OWNER_BUSY");
        }

        UUID existingId = groups.get(key);

        if(existingId != null){
            Entry existing = sessions.get(existingId);

            if(existing != null && live(existing) && existing.session.stompId.equals(stompId)) return existing.session;

            throw PeerCommandException.conflict("PEER_OWNER_BUSY");
        }

        // giới hạn tổng số session toàn server và giới hạn mỗi tài khoản
        if (sessions.size() >= properties.getMaxSessions()
                || accountCounts.getOrDefault(accountId, 0)
                >= properties.getMaxOwnerGroupsPerAccount()) {
            throw PeerCommandException.rateLimited();
        }

        // cấp session mới
        Session session = new Session(UUID.randomUUID(),
                accountId,
                groupId,
                stompId,
                generations.incrementAndGet());

        Entry entry = new Entry(
                session,
                authentication,
                nanoTime.getAsLong()
                        + properties.getOwnerLease().toNanos()
        );

        sessions.put(session.id(), entry);
        stompSessions.put(stompId, session.id());
        groups.put(key, session.id());
        accountCounts.merge(accountId, 1, Integer::sum);

        return session;
    }

    // xác thực và chặn phiên cũ
    public synchronized Session require(UUID accountId, UUID sessionId, long generation){
        Entry entry = sessions.get(sessionId);

        if(entry == null || !live(entry) || !entry.session.accountId().equals(accountId)
        || entry.session.generation() != generation){
            throw PeerCommandException.conflict("PEER_OWNER_STALE");
        }

        return entry.session;
    }

    // kiểm tra session khớp stompId ko tránh việc session khác dùng chung stomp
    public synchronized Session requireStomp(UUID accountId,
                                                        String stompId,
                                                        UUID sessionId,
                                                        long generation){
        Session session = require(accountId, sessionId, generation);

        if (!session.stompId().equals(stompId)) {
            throw PeerCommandException.forbidden();
        }

        return session;
    }

    public synchronized OwnerView heartbeat(Session session) {
        require(
                session.accountId(),
                session.id(),
                session.generation()
        );

        Entry entry = sessions.get(session.id());

        // Lease đã hết hạn thì require() đã từ chối.
        // Heartbeat muộn không được hồi sinh generation cũ.
        entry.deadline = nanoTime.getAsLong()
                + properties.getOwnerLease().toNanos();

        return view(session);
    }

    // tính lease còn lại để người dùng biết nhịp cần gửi heartbeat tiếp theo
    public synchronized OwnerView view(Session session) {
        require(
                session.accountId(),
                session.id(),
                session.generation()
        );

        Entry entry = sessions.get(session.id());

        long remainingNanos =
                Math.max(0L, entry.deadline - nanoTime.getAsLong());

        return new OwnerView(
                session.id(),
                session.generation(),
                Duration.ofNanos(remainingNanos).toMillis(),
                properties.getHeartbeatInterval().toMillis(),
                properties.getMaxPeerLinksPerSession(),
                properties.isDirectEnabled()
        );
    }

    public synchronized Session select(UUID accountId) {
        return sessions.values().stream()
                .filter(this::live)
                .map(entry -> entry.session)
                .filter(session -> session.accountId().equals(accountId))
                .max(Comparator.comparingLong(Session::generation))
                .orElseThrow(() ->
                        PeerCommandException.conflict(
                                "PEER_UNAVAILABLE"
                        )
                );
    }

    public synchronized void charge(Session session, Rate rate){


        require(session.accountId(), session.id(), session.generation());

        Entry entry = sessions.get(session.id());
        long now = nanoTime.getAsLong();

        Counter counter = entry.counters.computeIfAbsent(
                rate,
                ignored -> new Counter(now)
        );

        if(now - counter.startedAt >= rate.windowNanos){
            counter.startedAt = now;
            counter.count = 0;
        }

        if(++counter.count > rate.limit){
            throw PeerCommandException.rateLimited();
        }
    }

    // chủ động nhả quyền owner
    public void release(Session session) {
        Session removed;

        synchronized (this) {
            require(
                    session.accountId(),
                    session.id(),
                    session.generation()
            );

            removed = remove(session.id());
        }

        publishGone(removed);
    }


    private boolean live(Entry entry) {
        return entry.authentication.isAuthenticated()
                && !entry.authentication.isExpired()
                && entry.deadline - nanoTime.getAsLong() > 0;
    }

    // Chỉ gọi khi đã giữ monitor.
    private Session remove(UUID id) {
        Entry removed = sessions.remove(id);

        if (removed == null) {
            return null;
        }

        Session session = removed.session;
        stompSessions.remove(session.stompId(), session.id());

        groups.remove(
                new GroupKey(session.accountId(), session.groupId()),
                session.id()
        );

        accountCounts.computeIfPresent(
                session.accountId(),
                (ignored, count) -> count <= 1 ? null : count - 1
        );

        return session;
    }

    @EventListener
    public void disconnected(SessionDisconnectEvent event){
        List<Session> removed = new ArrayList<>();

        synchronized (this){
            List<UUID> ids = sessions.values().stream().map(e -> e.session).filter(s -> s.stompId().equals(event.getSessionId())).map(Session::id)
                    .toList();

            for(UUID id : ids){
                removed.add(remove(id));
            }
        }

        removed.forEach(this::publishGone);
    }

    @Scheduled(fixedDelay = 1000)
    public void expire() {
        List<Session> removed = new ArrayList<>();

        synchronized (this) {
            List<UUID> ids = sessions.values().stream()
                    .filter(entry -> !live(entry))
                    .map(entry -> entry.session.id())
                    .toList();

            for (UUID id : ids) {
                removed.add(remove(id));
            }
        }

        removed.forEach(this::publishGone);
    }

    private void publishGone(Session session) {
        if (session != null) {
            events.publishEvent(new OwnerGone(session));
        }
    }
}
