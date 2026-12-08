package com.chosinhvien.backend.listing.scheduler;

import com.chosinhvien.backend.listing.repository.MarketPostRepository;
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

            long delta = Long.parseLong( value);
            if(delta <= 0) continue;

            try{
                marketPostRepository.incrementViewCount(UUID.fromString(p), delta);
            }catch (Exception e) {
                // Nếu DB lỗi: trả lại view + ghi lại vào sổ để phút sau sync lại
                redisTemplate.opsForValue().increment(pendingKey, delta);
                redisTemplate.opsForSet().add(PENDING_VIEWS_PATTERN, p);
                log.error("Lỗi sync view post {}, đã hoàn trả +{} về Redis", p, delta, e);
            }
        }
    }
}
