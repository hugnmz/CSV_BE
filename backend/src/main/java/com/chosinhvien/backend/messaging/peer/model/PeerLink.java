package com.chosinhvien.backend.messaging.peer.model;

import com.chosinhvien.backend.messaging.peer.dto.LinkView;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public final class PeerLink {

    private final UUID id = UUID.randomUUID();
    private final UUID conversationId;
    private final PeerAccountPair pair;
    private final PeerSession first;
    private final PeerSession second;

    private boolean firstConsent;
    private boolean secondConsent;
    private long generation = 1;
    private long policyVersion = 1;
    private long revision = 1;
    private UUID negotiationId;
    private boolean answered;

    public PeerLink(
            UUID conversationId,
            PeerSession left,
            PeerSession right,
            boolean defaultDirect
    ) {
        this.conversationId = conversationId;
        this.pair = PeerAccountPair.of(left.accountId(), right.accountId());
        this.first = left.accountId().equals(pair.first()) ? left : right;
        this.second = first == left ? right : left;
        this.firstConsent = defaultDirect;
        this.secondConsent = defaultDirect;
    }

    public boolean directAllowed() {
        return firstConsent && secondConsent;
    }

    public boolean contains(UUID sessionId) {
        return first.id().equals(sessionId) || second.id().equals(sessionId);
    }

    public PeerSession remote(PeerSession self) {
        return first.id().equals(self.id()) ? second : first;
    }

    public LinkView view(PeerSession self) {
        boolean firstSide = first.id().equals(self.id());
        PeerSession remote = remote(self);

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
