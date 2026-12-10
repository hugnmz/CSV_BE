package com.chosinhvien.backend.messaging.peer.model;

import java.util.UUID;

public record PeerAccountPair(UUID first, UUID second) {

    public static PeerAccountPair of(UUID left, UUID right) {
        return left.compareTo(right) < 0
                ? new PeerAccountPair(left, right)
                : new PeerAccountPair(right, left);
    }
}
