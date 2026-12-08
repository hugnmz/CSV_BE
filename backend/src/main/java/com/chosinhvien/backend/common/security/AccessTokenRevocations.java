package com.chosinhvien.backend.common.security;

import com.chosinhvien.backend.auth.repository.AccessTokenRevocationRepository;
import com.chosinhvien.backend.auth.repository.AccessSessionRevocationRepository;
import com.chosinhvien.backend.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AccessTokenRevocations {
    public record Revoked(String fingerprint, UUID sessionId) { } // sự kiện phát ra mỗi khi thu hồi token
    public record Snapshot(Set<String> fingerprints, Set<UUID> sessions, Set<UUID> inactiveAccounts) {
        public Snapshot(Set<String> fingerprints, Set<UUID> sessions) { this(fingerprints, sessions, Set.of()); }
    }
    private final AccessTokenRevocationRepository tokens;
    private final AccessSessionRevocationRepository sessions;
    private final UserRepository users;
    private final ApplicationEventPublisher events;

    // check xem đã bị thu hồi hay chưa
    @Transactional(readOnly = true)
    public boolean revoked(String fingerprint, UUID sessionId) { return tokens.isRevoked(fingerprint, sessionId); }

    // thu hồi token
    @Transactional(timeout = 10)
    public void revoke(String fingerprint, UUID sessionId, Instant expiresAt) {
        if (!expiresAt.isAfter(Instant.now())) return;
        if (fingerprint != null) tokens.record(fingerprint, expiresAt);
        if (sessionId != null) sessions.record(sessionId, expiresAt);

        // public các token bị thu hồi
        events.publishEvent(new Revoked(fingerprint, sessionId));
    }

    // kiểm tra hàng loạt
    @Transactional(readOnly = true)
    public Snapshot snapshot(Collection<String> fingerprints, Collection<UUID> sessionIds, Collection<UUID> accountIds) {
        Instant now = Instant.now();
        Set<UUID> inactive = new HashSet<>(accountIds);
        if (!inactive.isEmpty()) inactive.removeAll(users.activeAccountIds(accountIds));
        return new Snapshot(fingerprints.isEmpty() ? Set.of() : tokens.findActive(fingerprints, now),
                sessionIds.isEmpty() ? Set.of() : sessions.findActive(sessionIds, now), Set.copyOf(inactive));
    }

    // dọn đình kị
    @Scheduled(fixedDelay = 3600000, scheduler = "chatAuthScheduler")
    @Transactional(timeout = 10)
    public void prune() { tokens.prune(); sessions.prune(); }
}
