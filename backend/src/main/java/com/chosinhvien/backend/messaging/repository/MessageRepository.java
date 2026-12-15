package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.Message;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface MessageRepository extends JpaRepository<Message, UUID>, MessageBatchRepository {
    boolean existsByAttachmentId(UUID attachmentId);

    @Query("SELECT m.attachmentId FROM Message m WHERE m.attachmentId IN :attachmentIds")
    List<UUID> findBoundAttachmentIds(@Param("attachmentIds") Collection<UUID> attachmentIds);

    @Query("SELECT m.clientMessageId FROM Message m " +
           "WHERE m.conversation.id = :conversationId AND m.clientMessageId IN :clientMessageIds")
    List<UUID> findExistingClientMessageIds(
            @Param("conversationId") UUID conversationId,
            @Param("clientMessageIds") Collection<UUID> clientMessageIds);

    @Query("select coalesce(max(m.sequenceNumber), 0L) from Message m where m.conversation.id = :conversationId")
    long findMaxSequence(@Param("conversationId") UUID conversationId);

    /**
     * Nhập tin từ Redis cũ: giữ nguyên ID/thời gian, không sinh ID mới hoặc chạy auditing.
     * ON CONFLICT giữ tính idempotent khi worker nhận lại record đã commit nhưng chưa ACK.
     * Native DML đi qua JPA và transaction service; không tạo kết nối JDBC riêng.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO messages(id, conversation_id, sender_id, content, sequence_number, created_at)
            VALUES (:id, :conversationId, :senderId, :content, :sequence, :createdAt)
            ON CONFLICT (id) DO NOTHING
            """, nativeQuery = true)
    int importLegacy(@Param("id") UUID id, @Param("conversationId") UUID conversationId,
            @Param("senderId") UUID senderId, @Param("content") String content,
            @Param("sequence") long sequence, @Param("createdAt") Instant createdAt);


    Optional<Message> findByConversationIdAndSenderIdAndClientMessageId(
            UUID conversationId, UUID senderId, UUID clientMessageId);

    @Query("SELECT m FROM Message m JOIN FETCH m.sender " +
           "WHERE m.conversation.id = :conversationId " +
           "AND (:cursor IS NULL OR m.sequenceNumber < :cursor) " +
           "ORDER BY m.sequenceNumber DESC")
    List<Message> findMessagesWithCursor(
            @Param("conversationId") UUID conversationId,
            @Param("cursor") Long cursor,
            Pageable pageable);

    @Query(value = """
            SELECT DISTINCT ON (conversation_id) * FROM messages
            WHERE conversation_id IN (:conversationIds)
            ORDER BY conversation_id, sequence_number DESC
            """, nativeQuery = true)
    List<Message> findLatestMessages(@Param("conversationIds") List<UUID> conversationIds);

    @Query("SELECT m FROM Message m WHERE m.conversation.id = :conversationId ORDER BY m.sequenceNumber DESC LIMIT 1")
    Optional<Message> findLatestMessage(@Param("conversationId") UUID conversationId);
}
