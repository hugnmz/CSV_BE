package com.chosinhvien.backend.messaging.config;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Fail ngay khi startup nếu cấu hình P2P không an toàn hoặc không nhất quán.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "app.chat.peer.enabled",
        havingValue = "true"
)
public class PeerStartupValidator implements InitializingBean {

    private final ChatProperties chatProperties;
    private final PeerProperties peerProperties;

    @Override
    public void afterPropertiesSet() {
        // Phase 5 phải dùng cùng durable writer/idempotency của phase 2.
        if (!chatProperties.isDurableEnabled()) {
            throw new IllegalStateException(
                    "Peer chat requires durable chat"
            );
        }

        Duration lease = peerProperties.getOwnerLease();
        Duration heartbeat = peerProperties.getHeartbeatInterval();

        if (lease == null
                || heartbeat == null
                || lease.compareTo(Duration.ofSeconds(30)) < 0
                || lease.compareTo(Duration.ofMinutes(2)) > 0
                || heartbeat.isNegative()
                || heartbeat.isZero()
                || heartbeat.multipliedBy(3).compareTo(lease) > 0) {
            throw new IllegalStateException(
                    "Invalid peer lease/heartbeat configuration"
            );
        }

        if (peerProperties.getMaxOwnerGroupsPerAccount() < 1
                || peerProperties.getMaxSessions() < 1
                || peerProperties.getMaxPeerLinks() < 1
                || peerProperties.getMaxPeerLinksPerSession() < 1) {
            throw new IllegalStateException(
                    "Peer capacity limits must be positive"
            );
        }

        if (peerProperties.getTurnUrls() == null
                || peerProperties.getTurnUrls().isEmpty()) {
            throw new IllegalStateException(
                    "Peer chat requires TURN URLs"
            );
        }

        for (String url : peerProperties.getTurnUrls()) {
            if (url == null
                    || !(url.startsWith("turn:")
                    || url.startsWith("turns:"))) {
                throw new IllegalStateException(
                        "Only TURN URLs are allowed"
                );
            }
        }

        String secret = peerProperties.getTurnSharedSecret();

        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException(
                    "TURN shared secret must contain at least 32 characters"
            );
        }

        Duration credentialTtl =
                peerProperties.getTurnCredentialTtl();

        if (credentialTtl == null
                || credentialTtl.compareTo(Duration.ofMinutes(1)) < 0
                || credentialTtl.compareTo(Duration.ofHours(1)) > 0) {
            throw new IllegalStateException(
                    "Invalid TURN credential TTL"
            );
        }
    }
}