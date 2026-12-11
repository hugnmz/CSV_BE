package com.chosinhvien.backend.listing.scheduler;

import com.chosinhvien.backend.listing.repository.MarketPostRepository;
import com.chosinhvien.backend.listing.service.RedisViewCountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;
@Component
@Slf4j
@RequiredArgsConstructor
public class ViewCountSyncScheduler {
    private final StringRedisTemplate redisTemplate;
    private final MarketPostRepository marketPostRepository;
    private static final String PENDING_VIEWS_PATTERN = "post:views:dirty_ids";
    private static final int BATCH_SIZE = 500;
    private final RedisViewCountService redisViewCountService;

    // Chạy vào giây thứ 0 của mỗi phút (cron = "0 * * * * *")
    @Scheduled(cron = "0 * * * * *")
    public void syncViewCountsToDb() {

        List<String> postIds = redisTemplate.opsForSet().pop(PENDING_VIEWS_PATTERN, BATCH_SIZE);
        if(postIds == null || postIds.isEmpty()){
            return;
        }

        log.info("Bắt đầu sync {} key view count từ Redis xuống DB...");
        for(String p : postIds){

            String pendingKey = "post:views:pending:" + p;
            String value = redisTemplate.opsForValue().getAndDelete(pendingKey);
            if(value == null) continue;

            long delta;
            try {
                delta = Long.parseLong(value);
            } catch (NumberFormatException ex) {
                log.error("Giá trị pending view không hợp lệ cho post {}: {}", p, value, ex);
                continue;
            }            if(delta <= 0) continue;

            try{
                redisViewCountService.incrementView(UUID.fromString(p), delta);
            }catch (Exception e) {
                // Nếu DB lỗi: trả lại view + ghi lại vào sổ để phút sau sync lại
                redisTemplate.opsForValue().increment(pendingKey, delta);
                redisTemplate.opsForSet().add(PENDING_VIEWS_PATTERN, p);
                log.error("Lỗi sync view post {}, đã hoàn trả +{} về Redis", p, delta, e);
            }
        }
    }
}
