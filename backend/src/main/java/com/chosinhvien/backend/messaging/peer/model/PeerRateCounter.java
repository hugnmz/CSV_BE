package com.chosinhvien.backend.messaging.peer.model;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public final class PeerRateCounter {

    private long startedAt;
    private int count;

    public PeerRateCounter(long startedAt) {
        this.startedAt = startedAt;
    }
}
