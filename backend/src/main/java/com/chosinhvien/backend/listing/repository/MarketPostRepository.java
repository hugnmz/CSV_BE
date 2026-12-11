package com.chosinhvien.backend.listing.repository;

import com.chosinhvien.backend.listing.common.MarketPostStatus;
import com.chosinhvien.backend.listing.entity.MarketPost;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MarketPostRepository extends JpaRepository<MarketPost, UUID> {

    // UC-10: Danh sách tin đăng theo người bán
    Page<MarketPost> findBySeller_IdAndStatus(UUID sellerId, MarketPostStatus status, Pageable pageable);

    // Đồng bộ sang Elasticsearch khi khởi động với đầy đủ relations
    @Query("SELECT DISTINCT m FROM MarketPost m " +
           "LEFT JOIN FETCH m.seller " +
           "LEFT JOIN FETCH m.school " +
           "LEFT JOIN FETCH m.category " +
           "LEFT JOIN FETCH m.location " +
           "LEFT JOIN FETCH m.textbookDetail " +
           "LEFT JOIN FETCH m.mediaList ml " +
           "LEFT JOIN FETCH ml.mediaAsset " +
           "WHERE m.status = :status")
    List<MarketPost> findAllForIndexingByStatus(@Param("status") MarketPostStatus status);

    @Query("SELECT DISTINCT m FROM MarketPost m " +
           "LEFT JOIN FETCH m.seller " +
           "LEFT JOIN FETCH m.school " +
           "LEFT JOIN FETCH m.category " +
           "LEFT JOIN FETCH m.location " +
           "LEFT JOIN FETCH m.textbookDetail " +
           "LEFT JOIN FETCH m.mediaList ml " +
           "LEFT JOIN FETCH ml.mediaAsset " +
           "WHERE m.id = :id")
    Optional<MarketPost> findForIndexingById(@Param("id") UUID id);

    @Query("SELECT m FROM MarketPost m " +
           "LEFT JOIN FETCH m.seller " +
           "LEFT JOIN FETCH m.school " +
           "LEFT JOIN FETCH m.category " +
           "LEFT JOIN FETCH m.location " +
           "LEFT JOIN FETCH m.textbookDetail " +
           "WHERE m.id = :id AND m.status != 'DELETED'")
    Optional<MarketPost> findDetailById(@Param("id") UUID id);

    // ViewCountSyncScheduler: atomic batch update từ Redis xuống DB
    @Modifying
    @Query("UPDATE MarketPost m SET m.viewCount = m.viewCount + :delta WHERE m.id = :postId")
    void incrementViewCount(@Param("postId") UUID postId, @Param("delta") long delta);

    @Query("""
        SELECT COUNT(m.id) FROM MarketPost m
        WHERE m.seller.id = :userId
          AND m.status = com.chosinhvien.backend.listing.common.MarketPostStatus.ACTIVE
    """)
    long countActiveListingsBySellerId(@Param("userId") UUID userId);

    @Query("""
        SELECT COUNT(m.id) FROM MarketPost m
        WHERE m.seller.id = :userId
          AND m.status = com.chosinhvien.backend.listing.common.MarketPostStatus.SOLD
    """)
    long countSoldListingsBySellerId(@Param("userId") UUID userId);

    @Query("""
        SELECT COUNT(m.id) FROM MarketPost m
        WHERE m.seller.id = :userId
          AND m.status = com.chosinhvien.backend.listing.common.MarketPostStatus.HIDDEN
    """)
    long countHiddenListingsBySellerId(@Param("userId") UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        select mk from MarketPost mk where mk.id = :id
    """)
    Optional<MarketPost> lockForMedia(@Param("id") UUID id);


    // kiểm tra xem bài này đã có lịch sử giao dịch nào hay chưa
    @Query(
            value = """
                    select exists(select 1 from transactions t where t.market_post_id = :id)
                    """, nativeQuery = true
    )
    boolean existsTransactionByPostId(@Param("id") UUID id);

    // Tìm danh sách bài đăng đang ẩn quá hạn (30 ngày) để worker kiểm tra và xóa vĩnh viễn
    @Query("select m.id from MarketPost m "
            + "where m.status = com.chosinhvien.backend.listing.common.MarketPostStatus.HIDDEN "
            + "and m.hiddenAt is not null and m.hiddenAt <= :cutoff "
            + "order by m.hiddenAt asc")
    List<UUID> findExpiredHiddenPostIds(@Param("cutoff") java.time.Instant cutoff, Pageable pageable);
}
