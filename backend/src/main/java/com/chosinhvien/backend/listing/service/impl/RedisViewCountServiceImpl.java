package com.chosinhvien.backend.listing.service.impl;

import com.chosinhvien.backend.listing.repository.MarketPostRepository;
import com.chosinhvien.backend.listing.service.RedisViewCountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.UUID;


@Service
@Slf4j
@RequiredArgsConstructor
public class RedisViewCountServiceImpl implements RedisViewCountService {
    private final StringRedisTemplate redisTemplate;
    private final MarketPostRepository marketPostRepository;

    private static final String VIEW_LOCK_PREFIX = "view_lock:post:";
    private static final String PENDING_VIEWS_PREFIX = "post:views:pending:";
    private static final String DIRTY_POST_IDS_KEY = "post:views:dirty_ids";
    private static final Duration DEDUP_TTL = Duration.ofMinutes(30);


    /**
     * Kiểm tra nếu Client chưa xem bài viết trong 30 phút thì tăng +1 pending view trong Redis.
     */
    public void incrementViewCountIfAllowed(UUID postId, UUID userId, String clientIp, String userAgent) {
        // Tạo Client Fingerprint Key
        String clientIdentity = (userId != null)
                ? "user:" + userId
                : "ip_ua:" + Math.abs((clientIp + "_" + userAgent).hashCode());
        String lockKey = VIEW_LOCK_PREFIX + postId + ":client:" + clientIdentity;
        // Dùng SET key 1 NX EX 1800 (Atomic Operation)
        Boolean isFirstViewIn30m = redisTemplate.opsForValue().setIfAbsent(lockKey, "1", DEDUP_TTL);
        if (Boolean.TRUE.equals(isFirstViewIn30m)) {
            String pendingKey = PENDING_VIEWS_PREFIX + postId;
            redisTemplate.opsForValue().increment(pendingKey, 1);
            redisTemplate.opsForSet().add(DIRTY_POST_IDS_KEY, postId.toString());
            log.debug("Tăng +1 view ngầm trên Redis cho post: {}, client: {}", postId, clientIdentity);
        }
    }


    /**
     * Lấy số lượt xem ngầm đang chờ flush từ Redis cho 1 bài viết.
     */
    public long getPendingViews(UUID postId) {
        String pendingKey = PENDING_VIEWS_PREFIX + postId;
        String val = redisTemplate.opsForValue().get(pendingKey);
        return val != null ? Long.parseLong(val) : 0L;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void incrementView(UUID postId, long delta) {
        marketPostRepository.incrementViewCount(postId, delta);
    }
}
