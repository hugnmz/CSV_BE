package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.Conversation;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, UUID>, ConversationBatchRepository {
    // Stream cũ có thể đến lệch thứ tự; không cho timestamp hội thoại lùi lại.
    @Modifying(flushAutomatically = true)
    @Query("""
            update Conversation c set c.updatedAt = :createdAt
            where c.id = :id and (c.updatedAt is null or c.updatedAt < :createdAt)
            """)
    int advanceLegacyUpdatedAt(@Param("id") UUID id, @Param("createdAt") Instant createdAt);


    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Conversation c WHERE c.id = :id")
    Optional<Conversation> findByIdForUpdate(@Param("id") UUID id);

    @Override
    @EntityGraph(attributePaths = {"buyer", "seller"})
    Optional<Conversation> findById(UUID id);

    @EntityGraph(attributePaths = {"buyer", "seller"})
    @Query("SELECT c FROM Conversation c " +
           "WHERE ((c.buyer.id = :u1 AND c.seller.id = :u2) OR (c.buyer.id = :u2 AND c.seller.id = :u1))")
    Optional<Conversation> findByParticipants(
            @Param("u1") UUID u1,
            @Param("u2") UUID u2);

    /**
     * Unique index V9 phân xử cả A→B/B→A đồng thời. DO NOTHING không làm transaction
     * bị aborted như bắt lỗi unique sau save(); service đọc lại dòng đã thắng insert.
     * Native DML chỉ dành cho ON CONFLICT đặc thù PostgreSQL, vẫn qua repository JPA.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO conversations(id, buyer_id, seller_id)
            VALUES (:id, :accountId, :partnerId)
            ON CONFLICT (LEAST(buyer_id, seller_id), GREATEST(buyer_id, seller_id)) DO NOTHING
            """, nativeQuery = true)
    int createIfAbsent(@Param("id") UUID id, @Param("accountId") UUID accountId,
            @Param("partnerId") UUID partnerId);

    @Query("SELECT c FROM Conversation c " +
           "LEFT JOIN FETCH c.buyer b " +
           "LEFT JOIN FETCH c.seller s " +
           "WHERE c.buyer.id = :userId OR c.seller.id = :userId " +
           "ORDER BY c.updatedAt DESC")
    List<Conversation> findAllByUserId(@Param("userId") UUID userId);
}
