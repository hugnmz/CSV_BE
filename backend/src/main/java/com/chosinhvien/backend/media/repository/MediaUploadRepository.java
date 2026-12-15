package com.chosinhvien.backend.media.repository;

import com.chosinhvien.backend.media.entity.MediaUpload;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MediaUploadRepository extends JpaRepository<MediaUpload, UUID> {

    // Khóa bi quan dòng MediaUpload theo ID để đồng bộ hóa confirm/cancel/bind
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from MediaUpload u where u.id = :id")
    Optional<MediaUpload> lock(@Param("id") UUID id);

    // Tra cứu lũy đẳng (idempotency) theo chủ sở hữu và requestId
    Optional<MediaUpload> findByOwnerIdAndRequestId(UUID ownerId, UUID requestId);

    Optional<MediaUpload> findByMediaAssetId(UUID mediaAssetId);

    List<MediaUpload> findByMediaAssetIdIn(Collection<UUID> mediaAssetIds);

    List<MediaUpload> findByOwnerIdAndRequestIdIn(UUID ownerId, Collection<UUID> requestIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from MediaUpload u where u.id in :ids order by u.id asc")
    List<MediaUpload> lockAllByIdInOrderById(@Param("ids") Collection<UUID> ids);

    Optional<MediaUpload> findByChatAttachmentId(UUID chatAttachmentId);

    List<MediaUpload> findBySessionIdOrderById(UUID sessionId);

    List<MediaUpload> findByAvatarUserId(UUID avatarUserId);

    // Tính tổng dung lượng (byte) người dùng đã giữ chỗ trong khoảng thời gian gần nhất (quota 24h)
    @Query("select coalesce(sum(u.sourceSize), 0) from MediaUpload u "
            + "where u.ownerId = :owner and u.createdAt >= :since")
    long reserved(@Param("owner") UUID owner, @Param("since") Instant since);

    // Đếm số lượt init của người dùng trong khoảng thời gian (rate limit theo phút)
    long countByOwnerIdAndCreatedAtGreaterThanEqual(UUID ownerId, Instant since);

    // Đếm số upload đang truyền hoặc đang xử lý của một người dùng
    @Query("select count(u) from MediaUpload u "
            + "where u.ownerId = :owner and u.status in ('PENDING_UPLOAD', 'PROCESSING')")
    long active(@Param("owner") UUID owner);

    // Đếm tổng backlog toàn hệ thống để UploadCapacityGuard áp dụng backpressure qua JPA
    @Query("select count(u) from MediaUpload u "
            + "where u.status in ('PENDING_UPLOAD', 'PROCESSING')")
    long countActiveBacklog();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT u
        FROM MediaUpload u
        WHERE u.sessionId = :sessionId
        ORDER BY u.id ASC
        """)
    List<MediaUpload> findAndLockBySessionIdOrderById(@Param("sessionId") UUID sessionId);
}
