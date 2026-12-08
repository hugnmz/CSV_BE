package com.chosinhvien.backend.media.worker;

import com.chosinhvien.backend.listing.repository.MarketPostRepository;
import com.chosinhvien.backend.media.service.ListingMediaLifecycleService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Worker định kỳ quét các bài đăng ở trạng thái HIDDEN quá 30 ngày
 * và gọi ListingMediaLifecycleService.purgeExpired() để xóa vĩnh viễn (tự động bỏ qua bài có giao dịch).
 */
@Component
@Slf4j
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
public class ExpiredListingPurgeWorker {

    private static final int BATCH_SIZE = 50;
    private static final Duration HIDDEN_RETENTION = Duration.ofDays(30);

    private final MarketPostRepository marketPostRepository;
    private final ListingMediaLifecycleService lifecycleService;
    private final Clock clock;

    public ExpiredListingPurgeWorker(
            MarketPostRepository marketPostRepository,
            ListingMediaLifecycleService lifecycleService,
            @Qualifier("mediaClock") Clock clock) {
        this.marketPostRepository = marketPostRepository;
        this.lifecycleService = lifecycleService;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 300_000, scheduler = "mediaScheduler")
    public void purgeHiddenListings() {
        Instant cutoff = clock.instant().minus(HIDDEN_RETENTION);
        List<UUID> postIds = marketPostRepository.findExpiredHiddenPostIds(cutoff, PageRequest.of(0, BATCH_SIZE));
        for (UUID postId : postIds) {
            try {
                lifecycleService.purgeExpired(postId);
            } catch (Exception ex) {
                log.warn("Không thể tự động xóa bài đăng ẩn quá hạn postId={}", postId, ex);
            }
        }
    }
}
