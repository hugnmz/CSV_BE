package com.chosinhvien.backend.messaging.peer.model;

import java.util.UUID;

public record PeerGroupKey(UUID accountId, UUID groupId) {
}
