package com.chosinhvien.backend.listing.service;

import java.util.UUID;

public interface RedisViewCountService {
    void incrementViewCountIfAllowed(UUID postId, UUID userId, String clientIp, String userAgent);

    long getPendingViews(UUID postId);

    void incrementView(UUID postId, long delta);
}
