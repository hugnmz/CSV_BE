package com.chosinhvien.backend.messaging.peer;

import com.chosinhvien.backend.messaging.config.PeerProperties;
import com.chosinhvien.backend.messaging.exception.PeerCommandException;
import com.chosinhvien.backend.messaging.service.ConversationAccessService;
import com.chosinhvien.backend.messaging.service.ExactSessionSender;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static com.chosinhvien.backend.messaging.peer.PeerProtocol.*;
import static com.chosinhvien.backend.messaging.peer.PeerSessionRegistry.Session;

/**
 * Một active link cho mỗi cặp account.
 *
 * Membership được kiểm tra qua service hiện có.
 * STOMP session đích luôn lấy từ registry của server.
 */
@Service
@ConditionalOnProperty(
        name = "app.chat.peer.enabled",
        havingValue = "true"
)
public class PeerLinkService {

    private record Pair(UUID first, UUID second) {

        private static Pair of(UUID left, UUID right) {
            return left.compareTo(right) < 0
                    ? new Pair(left, right)
                    : new Pair(right, left);
        }
    }

    private static final class Link {

        private final UUID id = UUID.randomUUID();
        private final UUID conversationId;
        private final Pair pair;
        private final Session first;
        private final Session second;

        private boolean firstConsent;
        private boolean secondConsent;
        private long generation = 1;
        private long policyVersion = 1;
        private long revision = 1;
        private UUID negotiationId;
        private boolean answered;

        private Link(
                UUID conversationId,
                Session left,
                Session right
        ) {
            this.conversationId = conversationId;
            this.pair = Pair.of(left.accountId(), right.accountId());

            this.first = left.accountId().equals(pair.first())
                    ? left
                    : right;

            this.second = first == left ? right : left;
        }

        private boolean directAllowed() {
            return firstConsent && secondConsent;
        }

        private boolean contains(UUID sessionId) {
            return first.id().equals(sessionId)
                    || second.id().equals(sessionId);
        }

        private Session remote(Session self) {
            return first.id().equals(self.id())
                    ? second
                    : first;
        }

        private LinkView view(Session self) {
            boolean firstSide = first.id().equals(self.id());
            Session remote = remote(self);

            return new LinkView(
                    id,
                    conversationId,
                    self.id(),
                    remote.id(),
                    remote.accountId(),
                    generation,
                    policyVersion,
                    revision,
                    firstSide,
                    directAllowed(),
                    firstSide ? firstConsent : secondConsent,
                    firstSide ? secondConsent : firstConsent
            );
        }
    }

    private record Delivery(
            Session target,
            Event event
    ) {
    }

    private final Object monitor = new Object();

    private final PeerProperties properties;
    private final PeerSessionRegistry sessions;
    private final ConversationAccessService access;
    private final ExactSessionSender sender;
    private final PeerSignalPolicy policy;

    private final Map<UUID, Link> links = new HashMap<>();
    private final Map<Pair, UUID> pairs = new HashMap<>();
    private final Map<UUID, Integer> sessionLinkCounts =
            new HashMap<>();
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

    public LinkView create(
            Session self,
            UUID conversationId
    ) {
        sessions.charge(self, PeerSessionRegistry.Rate.LINK);

        // Truy vấn DB ở ngoài monitor.
        UUID partnerId = access.partner(
                self.accountId(),
                conversationId,
                false
        );

        Session remote = sessions.select(partnerId);
        Link link;

        synchronized (monitor) {
            assertSession(self);
            assertSession(remote);

            Pair pair = Pair.of(self.accountId(), partnerId);
            UUID existingId = pairs.get(pair);

            if (existingId != null) {
                link = links.get(existingId);

                if (!link.contains(self.id())
                        || !link.conversationId.equals(conversationId)) {
                    throw PeerCommandException.conflict(
                            "PEER_OTHER_SESSION_SELECTED"
                    );
                }

                assertSession(link.remote(self));

                return link.view(self);
            }

            if (links.size() >= properties.getMaxPeerLinks()
                    || atCapacity(self)
                    || atCapacity(remote)) {
                throw PeerCommandException.rateLimited();
            }

            link = new Link(conversationId, self, remote);

            links.put(link.id, link);
            pairs.put(link.pair, link.id);

            sessionLinkCounts.merge(self.id(), 1, Integer::sum);
            sessionLinkCounts.merge(remote.id(), 1, Integer::sum);
            sessionLinks.computeIfAbsent(self.id(), ignored -> new HashSet<>()).add(link.id);
            sessionLinks.computeIfAbsent(remote.id(), ignored -> new HashSet<>()).add(link.id);
        }

        // Broker I/O luôn nằm ngoài monitor.
        publishViews(link);

        synchronized (monitor) {
            if (links.get(link.id) != link) {
                throw PeerCommandException.conflict("PEER_LINK_STALE");
            }
            assertSession(self);
            assertSession(link.remote(self));
            return link.view(self);
        }
    }

    public LinkView current(
            Session self,
            LinkAuth auth
    ) {
        verifyMembership(self, auth.linkId());

        synchronized (monitor) {
            return checked(self, auth).view(self);
        }
    }

    public List<LinkView> active(Session self) {
        synchronized (monitor) {
            assertSession(self);

            List<LinkView> result = new ArrayList<>();

            for (UUID id : sessionLinks.getOrDefault(self.id(), Set.of())) {
                Link link = links.get(id);

                try {
                    assertSession(link.remote(self));
                    result.add(link.view(self));
                } catch (PeerCommandException ignored) {
                    // Sweeper sẽ thu hồi link khi session bên kia hết hạn.
                }
            }

            return List.copyOf(result);
        }
    }

    public LinkView consent(
            Session self,
            ConsentCommand command
    ) {
        sessions.charge(self, PeerSessionRegistry.Rate.LINK);
        verifyMembership(self, command.auth().linkId());

        if (command.allowed() && !properties.isDirectEnabled()) {
            throw PeerCommandException.invalid(
                    "PEER_DIRECT_DISABLED"
            );
        }

        Link link;
        LinkView result;

        synchronized (monitor) {
            // Thu hồi consent được phép với snapshot policy cũ, nhưng owner vẫn phải hợp lệ.
            link = checked(self, command.auth(), !command.allowed());

            boolean previousPolicy = link.directAllowed();

            boolean ownConsent = link.first.id().equals(self.id())
                    ? link.firstConsent : link.secondConsent;
            if (ownConsent != command.allowed()) {
                link.revision++;
            }
            if (link.first.id().equals(self.id())) {
                link.firstConsent = command.allowed();
            } else {
                link.secondConsent = command.allowed();
            }

            if (previousPolicy != link.directAllowed()) {
                // Policy đổi thì bắt buộc tạo PC/negotiation mới.
                link.generation++;
                link.policyVersion++;
                link.negotiationId = null;
                link.answered = false;
            }

            result = link.view(self);
        }

        publishViews(link);

        return result;
    }

    public void signal(
            Session self,
            SignalCommand command
    ) {
        sessions.charge(self, PeerSessionRegistry.Rate.SIGNAL);
        verifyMembership(self, command.auth().linkId());

        if (command.kind() == SignalKind.CLOSE) {
            close(self, command.auth());
            return;
        }

        Delivery delivery;

        synchronized (monitor) {
            Link link = checked(self, command.auth());

            String sdp = null;
            Ice ice = null;

            switch (command.kind()) {
                case OFFER -> {
                    // Account first là offerer duy nhất.
                    // Không có hai offer hợp lệ cùng tranh một link.
                    if (!link.first.id().equals(self.id())
                            || link.negotiationId != null) {
                        throw PeerCommandException.conflict(
                                "PEER_NEGOTIATION_BUSY"
                        );
                    }

                    sdp = policy.sdp(
                            command.sdp(),
                            link.directAllowed()
                    );

                    link.negotiationId = command.negotiationId();
                }

                case ANSWER -> {
                    requireNegotiation(link, command.negotiationId());

                    if (!link.second.id().equals(self.id())
                            || link.answered) {
                        throw PeerCommandException.conflict(
                                "PEER_INVALID_ANSWER"
                        );
                    }

                    sdp = policy.sdp(
                            command.sdp(),
                            link.directAllowed()
                    );

                    link.answered = true;
                }

                case ICE -> {
                    requireNegotiation(link, command.negotiationId());

                    ice = policy.ice(
                            command.ice(),
                            link.directAllowed()
                    );
                }

                default -> throw PeerCommandException.invalid(
                        "PEER_INVALID_SIGNAL"
                );
            }

            Session remote = link.remote(self);

            delivery = new Delivery(
                    remote,
                    Event.success(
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
            Link removed = null;
            synchronized (monitor) {
                Link candidate = links.get(command.auth().linkId());
                if (candidate != null && candidate.generation == command.auth().generation()) {
                    removed = candidate;
                    remove(candidate);
                }
            }
            if (removed != null) publishClosed(removed);

            throw PeerCommandException.conflict(
                    "PEER_TARGET_GONE"
            );
        }
    }

    public void close(
            Session self,
            LinkAuth auth
    ) {
        Link removed;

        synchronized (monitor) {
            removed = checked(self, auth);
            remove(removed);
        }

        publishClosed(removed);
    }

    @EventListener
    public void ownerGone(
            PeerSessionRegistry.OwnerGone event
    ) {
        List<Link> removed;

        synchronized (monitor) {
            removed = links.values().stream()
                    .filter(link ->
                            link.contains(event.session().id())
                    )
                    .toList();

            removed.forEach(this::remove);
        }

        removed.forEach(this::publishClosed);
    }

    private void verifyMembership(
            Session self,
            UUID linkId
    ) {
        UUID conversationId;
        UUID expectedPartner;

        synchronized (monitor) {
            Link link = links.get(linkId);

            if (link == null || !link.contains(self.id())) {
                throw PeerCommandException.forbidden();
            }

            conversationId = link.conversationId;
            expectedPartner = link.remote(self).accountId();
        }

        UUID actualPartner = access.partner(
                self.accountId(),
                conversationId,
                false
        );

        if (!expectedPartner.equals(actualPartner)) {
            throw PeerCommandException.forbidden();
        }
    }

    // Chỉ gọi khi đã giữ monitor.
    private Link checked(
            Session self,
            LinkAuth auth
    ) {
        return checked(self, auth, false);
    }

    private Link checked(Session self, LinkAuth auth, boolean allowStalePolicy) {
        assertSession(self);

        if (!self.id().equals(auth.sessionId())
                || self.generation() != auth.ownerGeneration()) {
            throw PeerCommandException.forbidden();
        }

        Link link = links.get(auth.linkId());

        if (link == null
                || !link.contains(self.id())
                || (!allowStalePolicy && (link.generation != auth.generation()
                || link.policyVersion != auth.policyVersion()))) {
            throw PeerCommandException.conflict(
                    "PEER_LINK_STALE"
            );
        }

        assertSession(link.remote(self));

        return link;
    }

    private void assertSession(Session session) {
        sessions.require(
                session.accountId(),
                session.id(),
                session.generation()
        );
    }

    private boolean atCapacity(Session session) {
        return sessionLinkCounts.getOrDefault(session.id(), 0)
                >= properties.getMaxPeerLinksPerSession();
    }

    private void requireNegotiation(
            Link link,
            UUID negotiationId
    ) {
        if (!negotiationId.equals(link.negotiationId)) {
            throw PeerCommandException.conflict(
                    "PEER_NEGOTIATION_STALE"
            );
        }
    }

    // Chỉ gọi khi đã giữ monitor.
    private void remove(Link link) {
        if (links.remove(link.id) == null) {
            return;
        }

        pairs.remove(link.pair, link.id);

        decrement(link.first.id());
        decrement(link.second.id());
        for (UUID sessionId : List.of(link.first.id(), link.second.id())) {
            Set<UUID> ids = sessionLinks.get(sessionId);
            if (ids != null) {
                ids.remove(link.id);
                if (ids.isEmpty()) sessionLinks.remove(sessionId);
            }
        }
    }

    private void decrement(UUID sessionId) {
        sessionLinkCounts.computeIfPresent(
                sessionId,
                (ignored, count) -> count <= 1 ? null : count - 1
        );
    }

    private void publishViews(Link link) {
        List<Delivery> deliveries;

        synchronized (monitor) {
            if (links.get(link.id) != link) {
                return;
            }

            deliveries = List.of(
                    new Delivery(
                            link.first,
                            Event.success(
                                    "LINK",
                                    null,
                                    link.view(link.first)
                            )
                    ),
                    new Delivery(
                            link.second,
                            Event.success(
                                    "LINK",
                                    null,
                                    link.view(link.second)
                            )
                    )
            );
        }

        deliveries.forEach(this::deliver);
    }

    private void publishClosed(Link link) {
        Event event = Event.success(
                "CLOSED",
                null,
                new Closed(link.id, link.generation)
        );

        deliver(new Delivery(link.first, event));
        deliver(new Delivery(link.second, event));
    }

    private boolean deliver(Delivery delivery) {
        return sender.send(
                delivery.target().accountId(),
                delivery.target().stompId(),
                delivery.event()
        ) == ExactSessionSender.Result.ACCEPTED;
    }
}
