package com.chosinhvien.backend.media.service.impl;

import com.chosinhvien.backend.common.exception.BadRequestException;
import com.chosinhvien.backend.common.exception.BaseBusinessException;
import com.chosinhvien.backend.common.exception.ErrorCode;
import com.chosinhvien.backend.common.exception.ForbiddenException;
import com.chosinhvien.backend.common.exception.NotFoundException;
import com.chosinhvien.backend.common.security.UserPrincipal;
import com.chosinhvien.backend.listing.common.MarketPostStatus;
import com.chosinhvien.backend.listing.entity.MarketPost;
import com.chosinhvien.backend.listing.repository.MarketPostRepository;
import com.chosinhvien.backend.listing.service.ElasticsearchSyncService;
import com.chosinhvien.backend.media.dto.request.VisibilityRequest;
import com.chosinhvien.backend.media.service.ListingMediaLifecycleService;
import com.chosinhvien.backend.media.service.MediaListingBindingService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Quản lý vòng đời ẩn/hiện và xóa vĩnh viễn bài đăng gắn với chính sách giữ/dọn media.
 * Khóa bi quan bài đăng kết hợp kiểm tra lịch sử giao dịch để ngăn xóa bài đã có giao dịch.
 */
@ConditionalOnExpression("${app.media.enabled:false} and ${app.media.api-enabled:true}")
@Service
public class ListingMediaLifecycleServiceImpl implements ListingMediaLifecycleService {

    private static final Duration HIDDEN_RETENTION = Duration.ofDays(30);

    private final MarketPostRepository marketPostRepository;
    private final MediaListingBindingService mediaListingBindingService;
    private final ElasticsearchSyncService search;
    private final Clock clock;

    public ListingMediaLifecycleServiceImpl(
            MarketPostRepository marketPostRepository,
            MediaListingBindingService mediaListingBindingService,
            ElasticsearchSyncService search,
            @Qualifier("mediaClock") Clock clock) {
        this.marketPostRepository = marketPostRepository;
        this.mediaListingBindingService = mediaListingBindingService;
        this.search = search;
        this.clock = clock;
    }

    // Xóa vĩnh viễn bài đăng: chặn tuyệt đối nếu bài đã có lịch sử giao dịch
    @Transactional(timeout = 10)
    @Override
    public void delete(UUID id, UserPrincipal actor) {
        MarketPost marketPost = marketPostRepository.lockForMedia(id)
                .orElseThrow(() -> new NotFoundException("MarketPost", "id", id));

        requireOwner(marketPost, actor);

        // Ngoại lệ đã chốt: không cho phép xóa bài có lịch sử giao dịch để bảo toàn khóa ngoại
        if (hasTransactions(id)) {
            throw new BaseBusinessException(ErrorCode.LISTING_HAS_TRANSACTIONS);
        }

        // Gỡ toàn bộ media, lên lịch xóa object và xóa bài đăng
        purge(marketPost);
    }

    // Ẩn hoặc hiện lại bài đăng với kiểm soát optimistic locking (version)
    @Transactional(timeout = 10)
    @Override
    public void visibility(UUID id, UserPrincipal actor, VisibilityRequest visibilityRequest) {
        MarketPost marketPost = marketPostRepository.lockForMedia(id)
                .orElseThrow(() -> new NotFoundException("MarketPost", "id", id));

        requireOwner(marketPost, actor);

        // Chặn ghi đè trạng thái khi dữ liệu trên client đã cũ
        if (!Objects.equals(visibilityRequest.version(), marketPost.getVersion())) {
            throw new BadRequestException("Tin đăng đã thay đổi, vui lòng tải lại");
        }
        if (marketPost.getStatus() == MarketPostStatus.DELETED) {
            throw new BadRequestException("Bài đã xóa không thể khôi phục");
        }

        if (visibilityRequest.hidden()) {
            // Chuyển sang HIDDEN và lưu lại trạng thái trước đó + thời điểm ẩn (mốc 30 ngày)
            if (marketPost.getStatus() != MarketPostStatus.HIDDEN) {
                marketPost.setHiddenFromStatus(marketPost.getStatus());
                marketPost.setHiddenAt(clock.instant());
                marketPost.setStatus(MarketPostStatus.HIDDEN);
            }
        } else {
            // Bỏ ẩn: khôi phục về trạng thái trước khi ẩn (mặc định ACTIVE) và xóa mốc hiddenAt
            MarketPostStatus restored = marketPost.getHiddenFromStatus() == null
                    ? MarketPostStatus.ACTIVE
                    : marketPost.getHiddenFromStatus();
            marketPost.setStatus(restored);
            marketPost.setHiddenAt(null);
            marketPost.setHiddenFromStatus(null);
        }

        // Đồng bộ lại chỉ mục Elasticsearch sau khi thay đổi hiển thị
        search.indexPost(marketPost);
    }

    // Worker gọi định kỳ để xóa bài đăng đã ẩn đủ 30 ngày (tự động bỏ qua nếu có giao dịch hoặc đã bỏ ẩn)
    @Transactional(timeout = 10)
    @Override
    public boolean purgeExpired(UUID id) {
        MarketPost post = marketPostRepository.lockForMedia(id).orElse(null);
        Instant cutoff = clock.instant().minus(HIDDEN_RETENTION);

        // Kiểm tra lại đầy đủ điều kiện ngay trong transaction đã khóa để tránh cuộc đua với thao tác bỏ ẩn
        if (post == null
                || post.getStatus() != MarketPostStatus.HIDDEN
                || post.getHiddenAt() == null
                || post.getHiddenAt().isAfter(cutoff)
                || hasTransactions(id)) {
            return false;
        }

        purge(post);
        return true;
    }

    // Giải phóng toàn bộ media gắn với bài (chuyển sang DELETING), xóa khỏi Elasticsearch và DB
    private void purge(MarketPost post) {
        mediaListingBindingService.releaseAll(post);
        search.removePost(post.getId().toString());
        marketPostRepository.delete(post);
        marketPostRepository.flush();
    }

    private boolean hasTransactions(UUID id) {
        return marketPostRepository.existsTransactionByPostId(id);
    }

    private void requireOwner(MarketPost post, UserPrincipal actor) {
        boolean admin = actor.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        if (!post.getSeller().getId().equals(actor.getId()) && !admin) {
            throw new ForbiddenException("Không có quyền thay đổi bài đăng");
        }
    }
}
