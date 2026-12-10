package com.chosinhvien.backend.messaging.peer.model;

import com.chosinhvien.backend.messaging.config.ChatAuthenticationToken;
import com.chosinhvien.backend.messaging.enums.PeerRateLimitType;
import java.util.EnumMap;
import java.util.Map;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public final class PeerSessionEntry {

    private final PeerSession session;
    private final ChatAuthenticationToken authentication;
    private final Map<PeerRateLimitType, PeerRateCounter> counters = new EnumMap<>(PeerRateLimitType.class);

    private long deadline;

    public PeerSessionEntry(
            PeerSession session,
            ChatAuthenticationToken authentication,
            long deadline
    ) {
        this.session = session;
        this.authentication = authentication;
        this.deadline = deadline;
    }
}
