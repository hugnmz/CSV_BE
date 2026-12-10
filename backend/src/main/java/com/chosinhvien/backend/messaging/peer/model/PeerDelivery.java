package com.chosinhvien.backend.messaging.peer.model;

import com.chosinhvien.backend.messaging.peer.dto.PeerEvent;

public record PeerDelivery(
        PeerSession target,
        PeerEvent event
) {
}
