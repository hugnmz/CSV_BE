package com.chosinhvien.backend.messaging.enums;

import java.time.Duration;
import lombok.Getter;

@Getter
public enum PeerRateLimitType {
    SIGNAL(90, Duration.ofSeconds(1)),
    LINK(12, Duration.ofMinutes(1)),
    CREDENTIAL(12, Duration.ofMinutes(1));

    private final int limit;
    private final long windowNanos;

    PeerRateLimitType(int limit, Duration window) {
        this.limit = limit;
        this.windowNanos = window.toNanos();
    }
}
