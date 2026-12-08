package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.Message;
import com.chosinhvien.backend.messaging.repository.projection.ChatMessageProjection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Truy vấn JPA chỉ lấy projection cần dùng, tránh tải entity/quan hệ gây N+1 khi đồng bộ. */
public interface ChatMessageQueryRepository extends Repository<Message, UUID> {
    @Query("""
            select new com.chosinhvien.backend.messaging.repository.projection.ChatMessageProjection(
                m.id, c.id, s.id, s.fullName, m.content, m.sequenceNumber, m.createdAt,
                cast(m.clientMessageId as String), m.kind, r.receivedAt, r.readAt,
                w.sequenceNumber, w.readAt, m.attachmentId)
            from Message m join m.sender s join m.conversation c
            left join ChatReceiptState r on r.messageId = m.id
            left join ChatReadWatermark w on w.id.conversationId = c.id
                and w.id.userId = case when m.sender.id = c.buyer.id then c.seller.id else c.buyer.id end
            where m.id = :id
            """)
    Optional<ChatMessageProjection> byId(@Param("id") UUID id);

    @Query("""
            select new com.chosinhvien.backend.messaging.repository.projection.ChatMessageProjection(
                m.id, c.id, s.id, s.fullName, m.content, m.sequenceNumber, m.createdAt,
                cast(m.clientMessageId as String), m.kind, r.receivedAt, r.readAt,
                w.sequenceNumber, w.readAt, m.attachmentId)
            from Message m join m.sender s join m.conversation c
            left join ChatReceiptState r on r.messageId = m.id
            left join ChatReadWatermark w on w.id.conversationId = c.id
                and w.id.userId = case when m.sender.id = c.buyer.id then c.seller.id else c.buyer.id end
            where (c.buyer.id = :account or c.seller.id = :account) and m.id in :ids
            """)
    List<ChatMessageProjection> authorizedSnapshots(@Param("account") UUID account, @Param("ids") List<UUID> ids);

    @Query("""
            select new com.chosinhvien.backend.messaging.repository.projection.ChatMessageProjection(
                m.id, c.id, s.id, s.fullName, m.content, m.sequenceNumber, m.createdAt,
                cast(m.clientMessageId as String), m.kind, r.receivedAt, r.readAt,
                w.sequenceNumber, w.readAt, m.attachmentId)
            from Message m join m.sender s join m.conversation c
            left join ChatReceiptState r on r.messageId = m.id
            left join ChatReadWatermark w on w.id.conversationId = c.id
                and w.id.userId = case when m.sender.id = c.buyer.id then c.seller.id else c.buyer.id end
            where c.id = :conversation and m.sequenceNumber > :cursor order by m.sequenceNumber asc
            """)
    List<ChatMessageProjection> findAfter(@Param("conversation") UUID conversation, @Param("cursor") long cursor, Pageable pageable);

    @Query("""
            select new com.chosinhvien.backend.messaging.repository.projection.ChatMessageProjection(
                m.id, c.id, s.id, s.fullName, m.content, m.sequenceNumber, m.createdAt,
                cast(m.clientMessageId as String), m.kind, r.receivedAt, r.readAt,
                w.sequenceNumber, w.readAt, m.attachmentId)
            from Message m join m.sender s join m.conversation c
            left join ChatReceiptState r on r.messageId = m.id
            left join ChatReadWatermark w on w.id.conversationId = c.id
                and w.id.userId = case when m.sender.id = c.buyer.id then c.seller.id else c.buyer.id end
            where c.id = :conversation and m.sequenceNumber < :cursor order by m.sequenceNumber desc
            """)
    List<ChatMessageProjection> findBefore(@Param("conversation") UUID conversation, @Param("cursor") long cursor, Pageable pageable);

    @Query("select m.conversation.id from Message m where m.id = :messageId")
    Optional<UUID> findConversationId(@Param("messageId") UUID messageId);
}
