package com.chosinhvien.backend.common.security;

import com.chosinhvien.backend.auth.repository.AccessSessionRevocationRepository;
import com.chosinhvien.backend.auth.repository.AccessTokenRevocationRepository;
import com.chosinhvien.backend.auth.repository.UserRepository;
import com.chosinhvien.backend.common.security.model.AccessTokenRevokedEvent;
import com.chosinhvien.backend.common.security.model.RevocationSnapshot;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AccessTokenRevocations {

    private final AccessTokenRevocationRepository tokens;
    private final AccessSessionRevocationRepository sessions;
    private final UserRepository users;
    private final ApplicationEventPublisher events;

    @Transactional(readOnly = true)
    public boolean revoked(String fingerprint, UUID sessionId) {
        return tokens.isRevoked(fingerprint, sessionId);
    }

    @Transactional(timeout = 10)
    public void revoke(String fingerprint, UUID sessionId, Instant expiresAt) {
        if (!expiresAt.isAfter(Instant.now())) {
            return;
        }

        if (fingerprint != null) {
            tokens.record(fingerprint, expiresAt);
        }

        if (sessionId != null) {
            sessions.record(sessionId, expiresAt);
        }

        events.publishEvent(new AccessTokenRevokedEvent(fingerprint, sessionId));
    }

    @Transactional(readOnly = true)
    public RevocationSnapshot snapshot(
            Collection<String> fingerprints,
            Collection<UUID> sessionIds,
            Collection<UUID> accountIds
    ) {
        Instant now = Instant.now();
        Set<UUID> inactive = new HashSet<>(accountIds);

        if (!inactive.isEmpty()) {
            inactive.removeAll(users.activeAccountIds(accountIds));
        }

        return new RevocationSnapshot(
                fingerprints.isEmpty() ? Set.of() : tokens.findActive(fingerprints, now),
                sessionIds.isEmpty() ? Set.of() : sessions.findActive(sessionIds, now),
                Set.copyOf(inactive)
        );
    }

    @Scheduled(fixedDelay = 3600000, scheduler = "chatAuthScheduler")
    @Transactional(timeout = 10)
    public void prune() {
        tokens.prune();
        sessions.prune();
    }
}
