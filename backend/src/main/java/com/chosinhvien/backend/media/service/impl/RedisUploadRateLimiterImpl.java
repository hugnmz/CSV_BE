package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.media.config.MediaUploadProperties;
import com.chosinhvien.backend.media.exception.MediaException;
import com.chosinhvien.backend.media.service.UploadRateLimiter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

/**
 * Giới hạn tần suất khởi tạo upload theo phút trên Redis (cửa sổ cố định 60 giây),
 * tránh khóa bi quan dòng User trong PostgreSQL khi người dùng upload nhiều ảnh cùng lúc.
 */
@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class RedisUploadRateLimiterImpl implements UploadRateLimiter {

    private static final String KEY_PREFIX = "media:upload:rpm:";

    private final StringRedisTemplate redisTemplate;
    private final MediaUploadProperties properties;

    @Override
    public void checkAndConsume(UUID ownerId, int count) {
        int limit = properties.getPerMinute();
        if (limit <= 0 || count <= 0) {
            return;
        }
        String key = KEY_PREFIX + ownerId;
        try {
            Long current = redisTemplate.opsForValue().increment(key, count);
            if (current != null && current == count) {
                redisTemplate.expire(key, Duration.ofSeconds(60));
            }
            if (current != null && current > limit) {
                throw MediaException.quota("UPLOAD_QUOTA_EXCEEDED");
            }
        } catch (MediaException ex) {
            throw ex;
        } catch (Exception ex) {
            // Fail-open an toàn nếu Redis gián đoạn tạm thời để không làm hỏng luồng đăng bài/chat
            log.warn("Không thể kiểm tra Redis upload rate limit cho user={}: {}", ownerId, ex.getMessage());
        }
    }
}
