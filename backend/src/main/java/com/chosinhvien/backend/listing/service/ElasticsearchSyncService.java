package com.chosinhvien.backend.listing.service;

import com.chosinhvien.backend.listing.document.MarketPostDocument;
import com.chosinhvien.backend.listing.entity.MarketPost;
import com.chosinhvien.backend.listing.repository.CommentRepository;
import com.chosinhvien.backend.listing.repository.MarketPostSearchRepository;
import com.chosinhvien.backend.media.service.MediaUrlResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class ElasticsearchSyncService {

    private final MarketPostSearchRepository marketPostSearchRepository;
    private final CommentRepository commentRepository;
    private final MediaUrlResolver mediaUrlResolver;
    private final com.chosinhvien.backend.listing.repository.MarketPostRepository marketPostRepository;

    /**
     * Index (tạo mới hoặc cập nhật) một bài đăng lên Elasticsearch.
     * Được gọi bất đồng bộ sau mỗi thao tác: createListing, updateListing, deleteListing, markAsSold.
     */
    @Async("customThreadPool")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public void indexPost(MarketPost post) {
        try {
            MarketPost fullPost = marketPostRepository.findForIndexingById(post.getId())
                    .orElse(post);
            MarketPostDocument doc = toDocument(fullPost);
            marketPostSearchRepository.save(doc);
            log.debug("ES indexed post {}, status={}", fullPost.getId(), fullPost.getStatus());
        } catch (Exception e) {
            log.error("ES index FAILED for post {}: {}", post.getId(), e.getMessage(), e);
            // Không throw — ES fail không được block luồng chính PostgreSQL
        }
    }

    /**
     * Xóa hoàn toàn document khỏi Elasticsearch (dùng khi xóa cứng - hard delete).
     * Với soft delete (HIDDEN/DELETED), gọi indexPost() để cập nhật status trong ES.
     */
    @Async("customThreadPool")
    public void removePost(String postId) {
        try {
            marketPostSearchRepository.deleteById(postId);
            log.debug("ES removed post {}", postId);
        } catch (Exception e) {
            log.error("ES remove FAILED for post {}: {}", postId, e.getMessage(), e);
        }
    }

    /**
     * Map JPA Entity → Elasticsearch Document.
     * Tất cả field phẳng (denormalized) để tránh join trong ES query.
     */
    private MarketPostDocument toDocument(MarketPost post) {
        // Lấy thumbnail từ media có sortOrder nhỏ nhất
        String thumbnailUrl = null;
        if (post.getMediaList() != null && !post.getMediaList().isEmpty()) {
            thumbnailUrl = post.getMediaList().stream()
                    .min((a, b) -> Integer.compare(a.getSortOrder(), b.getSortOrder()))
                    .map(m -> {
                        var asset = m.getMediaAsset();
                        String key = asset.getThumbnailObjectKey() != null ? asset.getThumbnailObjectKey() : asset.getObjectKey();
                        return mediaUrlResolver.resolveUrl(key);
                    })
                    .orElse(null);
        }

        return MarketPostDocument.builder()
                .id(post.getId().toString())
                .title(post.getTitle())
                .description(post.getDescription())
                .status(post.getStatus().name())
                .price(post.getPrice())
                // Category
                .categoryId(post.getCategory() != null ? post.getCategory().getId().toString() : null)
                .categoryName(post.getCategory() != null ? post.getCategory().getName() : null)
                .isTextbook(post.getCategory() != null ? post.getCategory().getIsTextbook() : Boolean.FALSE)
                .courseCode(post.getTextbookDetail() != null ? post.getTextbookDetail().getCourseCode() : null)
                // School & Location
                .schoolId(post.getSchool() != null ? post.getSchool().getId().toString() : null)
                .schoolName(post.getSchool() != null ? post.getSchool().getName() : null)
                .locationId(post.getLocation() != null ? post.getLocation().getId().toString() : null)
                // Seller
                .sellerId(post.getSeller() != null ? post.getSeller().getId().toString() : null)
                .sellerName(post.getSeller() != null ? post.getSeller().getFullName() : null)
                .sellerAvatarUrl(post.getSeller() != null ? post.getSeller().getAvatarUrl() : null)
                .sellerReputationScore(post.getSeller() != null ? post.getSeller().getReputationScore() : null)
                // Media
                .thumbnailUrl(thumbnailUrl)
                // Metrics & Timestamps
                .viewCount(post.getViewCount())
                .commentCount(commentRepository.countByMarketPost_IdAndIsDeletedFalse(post.getId()))
                .createdAt(post.getCreatedAt())
                .updatedAt(post.getUpdatedAt())
                .build();
    }
}
