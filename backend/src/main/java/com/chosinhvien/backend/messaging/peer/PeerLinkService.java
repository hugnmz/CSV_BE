package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.messaging.config.PeerProperties;
import com.chosinhvien.backend.messaging.enums.PeerRateLimitType;
import com.chosinhvien.backend.messaging.enums.PeerSignalKind;
import com.chosinhvien.backend.messaging.enums.SessionSendResult;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;
import com.chosinhvien.backend.messaging.peer.dto.ConsentCommand;
import com.chosinhvien.backend.messaging.peer.dto.Ice;
import com.chosinhvien.backend.messaging.peer.dto.LinkAuth;
import com.chosinhvien.backend.messaging.peer.dto.LinkView;
import com.chosinhvien.backend.messaging.peer.dto.PeerClosedEvent;
import com.chosinhvien.backend.messaging.peer.dto.PeerEvent;
import com.chosinhvien.backend.messaging.peer.dto.SignalCommand;
import com.chosinhvien.backend.messaging.peer.dto.SignalFrame;
import com.chosinhvien.backend.messaging.peer.model.OwnerGoneEvent;
import com.chosinhvien.backend.messaging.peer.model.PeerAccountPair;
import com.chosinhvien.backend.messaging.peer.model.PeerDelivery;
import com.chosinhvien.backend.messaging.peer.model.PeerLink;
import com.chosinhvien.backend.messaging.peer.model.PeerSession;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import com.chosinhvien.backend.messaging.service.ExactSessionSender;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(name = "app.chat.peer.enabled", havingValue = "true")
public class PeerLinkService {

    private final Object monitor = new Object();

    private final PeerProperties properties;
    private final PeerSessionRegistry sessions;
    private final ConversationAccessService access;
    private final ExactSessionSender sender;
    private final PeerSignalPolicy policy;

    private final Map<UUID, PeerLink> links = new HashMap<>();
    private final Map<PeerAccountPair, UUID> pairs = new HashMap<>();
    private final Map<UUID, Integer> sessionLinkCounts = new HashMap<>();
    private final Map<UUID, Set<UUID>> sessionLinks = new HashMap<>();

    public PeerLinkService(
            PeerProperties properties,
            PeerSessionRegistry sessions,
            ConversationAccessService access,
            ExactSessionSender sender,
            PeerSignalPolicy policy
    ) {
        this.properties = properties;
        this.sessions = sessions;
        this.access = access;
        this.sender = sender;
        this.policy = policy;
    }

    public LinkView create(PeerSession self, UUID conversationId) {
        sessions.charge(self, PeerRateLimitType.LINK);

        UUID partnerId = access.partner(self.accountId(), conversationId, false);
        PeerSession remote = sessions.select(partnerId);
        PeerLink link;

        synchronized (monitor) {
            assertSession(self);
            assertSession(remote);

            PeerAccountPair pair = PeerAccountPair.of(self.accountId(), partnerId);
            UUID existingId = pairs.get(pair);

            if (existingId != null) {
                link = links.get(existingId);

                if (!link.contains(self.id()) || !link.getConversationId().equals(conversationId)) {
                    throw PeerCommandException.conflict("PEER_OTHER_SESSION_SELECTED");
                }

                assertSession(link.remote(self));
                return link.view(self);
            }

            if (links.size() >= properties.getMaxPeerLinks() || atCapacity(self) || atCapacity(remote)) {
                throw PeerCommandException.rateLimited();
            }

            link = new PeerLink(conversationId, self, remote, properties.isDirectEnabled());
            registerLink(link, self.id(), remote.id());
        }

        publishViews(link);

        synchronized (monitor) {
            if (links.get(link.getId()) != link) {
                throw PeerCommandException.conflict("PEER_LINK_STALE");
            }

            assertSession(self);
            assertSession(link.remote(self));

            return link.view(self);
        }
    }

    public LinkView current(PeerSession self, LinkAuth auth) {
        verifyMembership(self, auth.linkId());

        synchronized (monitor) {
            return checked(self, auth).view(self);
        }
    }

    public List<LinkView> active(PeerSession self) {
        synchronized (monitor) {
            assertSession(self);

            List<LinkView> result = new ArrayList<>();

            for (UUID id : sessionLinks.getOrDefault(self.id(), Set.of())) {
                PeerLink link = links.get(id);

                try {
                    assertSession(link.remote(self));
                    result.add(link.view(self));
                } catch (PeerCommandException ignored) {
                    continue;
                }
            }

            return List.copyOf(result);
        }
    }

    public LinkView consent(PeerSession self, ConsentCommand command) {
        sessions.charge(self, PeerRateLimitType.LINK);
        verifyMembership(self, command.auth().linkId());

        if (command.allowed() && !properties.isDirectEnabled()) {
            throw PeerCommandException.invalid("PEER_DIRECT_DISABLED");
        }

        PeerLink link;
        LinkView result;

        synchronized (monitor) {
            link = checked(self, command.auth(), !command.allowed());

            boolean previousPolicy = link.directAllowed();
            boolean firstSide = link.getFirst().id().equals(self.id());
            boolean ownConsent = firstSide ? link.isFirstConsent() : link.isSecondConsent();

            if (ownConsent != command.allowed()) {
                link.setRevision(link.getRevision() + 1);
            }

            if (firstSide) {
                link.setFirstConsent(command.allowed());
            } else {
                link.setSecondConsent(command.allowed());
            }

            if (previousPolicy != link.directAllowed()) {
                link.setGeneration(link.getGeneration() + 1);
                link.setPolicyVersion(link.getPolicyVersion() + 1);
                link.setNegotiationId(null);
                link.setAnswered(false);
            }

            result = link.view(self);
        }

        publishViews(link);

        return result;
    }

    public void signal(PeerSession self, SignalCommand command) {
        sessions.charge(self, PeerRateLimitType.SIGNAL);
        verifyMembership(self, command.auth().linkId());

        if (command.kind() == PeerSignalKind.CLOSE) {
            close(self, command.auth());
            return;
        }

        PeerDelivery delivery;

        synchronized (monitor) {
            PeerLink link = checked(self, command.auth());
            String sdp = null;
            Ice ice = null;

            switch (command.kind()) {
                case OFFER -> {
                    if (!link.getFirst().id().equals(self.id()) || link.getNegotiationId() != null) {
                        throw PeerCommandException.conflict("PEER_NEGOTIATION_BUSY");
                    }

                    sdp = policy.sdp(command.sdp(), link.directAllowed());
                    link.setNegotiationId(command.negotiationId());
                }

                case ANSWER -> {
                    requireNegotiation(link, command.negotiationId());

                    if (!link.getSecond().id().equals(self.id()) || link.isAnswered()) {
                        throw PeerCommandException.conflict("PEER_INVALID_ANSWER");
                    }

                    sdp = policy.sdp(command.sdp(), link.directAllowed());
                    link.setAnswered(true);
                }

                case ICE -> {
                    requireNegotiation(link, command.negotiationId());
                    ice = policy.ice(command.ice(), link.directAllowed());
                }

                default -> throw PeerCommandException.invalid("PEER_INVALID_SIGNAL");
            }

            PeerSession remote = link.remote(self);
            delivery = new PeerDelivery(
                    remote,
                    PeerEvent.success(
                            "SIGNAL",
                            null,
                            new SignalFrame(
                                    link.view(remote),
                                    command.negotiationId(),
                                    command.kind(),
                                    sdp,
                                    ice
                            )
                    )
            );
        }

        if (!deliver(delivery)) {
            PeerLink removed = null;

            synchronized (monitor) {
                PeerLink candidate = links.get(command.auth().linkId());
                if (candidate != null && candidate.getGeneration() == command.auth().generation()) {
                    removed = candidate;
                    remove(candidate);
                }
            }

            if (removed != null) {
                publishClosed(removed);
            }

            throw PeerCommandException.conflict("PEER_TARGET_GONE");
        }
    }

    public void close(PeerSession self, LinkAuth auth) {
        PeerLink removed;

        synchronized (monitor) {
            removed = checked(self, auth);
            remove(removed);
        }

        publishClosed(removed);
    }

    @EventListener
    public void ownerGone(OwnerGoneEvent event) {
        List<PeerLink> removed;

        synchronized (monitor) {
            removed = links.values().stream()
                    .filter(link -> link.contains(event.session().id()))
                    .toList();

            removed.forEach(this::remove);
        }

        removed.forEach(this::publishClosed);
    }

    private void registerLink(PeerLink link, UUID selfSessionId, UUID remoteSessionId) {
        links.put(link.getId(), link);
        pairs.put(link.getPair(), link.getId());

        sessionLinkCounts.merge(selfSessionId, 1, Integer::sum);
        sessionLinkCounts.merge(remoteSessionId, 1, Integer::sum);
        sessionLinks.computeIfAbsent(selfSessionId, ignored -> new HashSet<>()).add(link.getId());
        sessionLinks.computeIfAbsent(remoteSessionId, ignored -> new HashSet<>()).add(link.getId());
    }

    private void verifyMembership(PeerSession self, UUID linkId) {
        UUID conversationId;
        UUID expectedPartner;

        synchronized (monitor) {
            PeerLink link = links.get(linkId);

            if (link == null || !link.contains(self.id())) {
                throw PeerCommandException.forbidden();
            }

            conversationId = link.getConversationId();
            expectedPartner = link.remote(self).accountId();
        }

        UUID actualPartner = access.partner(self.accountId(), conversationId, false);
        if (!expectedPartner.equals(actualPartner)) {
            throw PeerCommandException.forbidden();
        }
    }

    private PeerLink checked(PeerSession self, LinkAuth auth) {
        return checked(self, auth, false);
    }

    private PeerLink checked(PeerSession self, LinkAuth auth, boolean allowStalePolicy) {
        assertSession(self);

        if (!self.id().equals(auth.sessionId()) || self.generation() != auth.ownerGeneration()) {
            throw PeerCommandException.forbidden();
        }

        PeerLink link = links.get(auth.linkId());

        if (link == null
                || !link.contains(self.id())
                || (!allowStalePolicy && (link.getGeneration() != auth.generation()
                || link.getPolicyVersion() != auth.policyVersion()))) {
            throw PeerCommandException.conflict("PEER_LINK_STALE");
        }

        assertSession(link.remote(self));

        return link;
    }

    private void assertSession(PeerSession session) {
        sessions.require(session.accountId(), session.id(), session.generation());
    }

    private boolean atCapacity(PeerSession session) {
        return sessionLinkCounts.getOrDefault(session.id(), 0) >= properties.getMaxPeerLinksPerSession();
    }

    private void requireNegotiation(PeerLink link, UUID negotiationId) {
        if (!negotiationId.equals(link.getNegotiationId())) {
            throw PeerCommandException.conflict("PEER_NEGOTIATION_STALE");
        }
    }

    private void remove(PeerLink link) {
        if (links.remove(link.getId()) == null) {
            return;
        }

        pairs.remove(link.getPair(), link.getId());
        decrement(link.getFirst().id());
        decrement(link.getSecond().id());

        for (UUID sessionId : List.of(link.getFirst().id(), link.getSecond().id())) {
            Set<UUID> ids = sessionLinks.get(sessionId);
            if (ids != null) {
                ids.remove(link.getId());
                if (ids.isEmpty()) {
                    sessionLinks.remove(sessionId);
                }
            }
        }
    }

    private void decrement(UUID sessionId) {
        sessionLinkCounts.computeIfPresent(
                sessionId,
                (ignored, count) -> count <= 1 ? null : count - 1
        );
    }

    private void publishViews(PeerLink link) {
        List<PeerDelivery> deliveries;

        synchronized (monitor) {
            if (links.get(link.getId()) != link) {
                return;
            }

            deliveries = List.of(
                    new PeerDelivery(
                            link.getFirst(),
                            PeerEvent.success("LINK", null, link.view(link.getFirst()))
                    ),
                    new PeerDelivery(
                            link.getSecond(),
                            PeerEvent.success("LINK", null, link.view(link.getSecond()))
                    )
            );
        }

        deliveries.forEach(this::deliver);
    }

    private void publishClosed(PeerLink link) {
        PeerEvent event = PeerEvent.success(
                "CLOSED",
                null,
                new PeerClosedEvent(link.getId(), link.getGeneration())
        );

        deliver(new PeerDelivery(link.getFirst(), event));
        deliver(new PeerDelivery(link.getSecond(), event));
    }

    private boolean deliver(PeerDelivery delivery) {
        return sender.send(
                delivery.target().accountId(),
                delivery.target().stompId(),
                delivery.event()
        ) == SessionSendResult.ACCEPTED;
    }
}
