package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.Conversation;
import com.chosinhvien.backend.messaging.repository.projection.ChatInboxProjection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Đọc unread từ watermark chính thức, không cộng số lần nhận event STOMP. */
public interface ChatInboxRepository extends Repository<Conversation, UUID> {
    // Đếm riêng tin của đối phương sau watermark; hội thoại chưa có watermark lấy mốc 0.
    // Projection lấy đủ dữ liệu bằng một query, không truy vấn riêng từng hội thoại.
    @Query("""
            select new com.chosinhvien.backend.messaging.repository.projection.ChatInboxProjection(
                c.id,
                (select count(m.id) from Message m where m.conversation.id = c.id
                    and m.sender.id <> :accountId and m.sequenceNumber > coalesce(w.sequenceNumber, 0L)),
                coalesce(w.sequenceNumber, 0L))
            from Conversation c left join ChatReadWatermark w
                on w.id.conversationId = c.id and w.id.userId = :accountId
            where c.buyer.id = :accountId or c.seller.id = :accountId
            """)
    List<ChatInboxProjection> findByAccount(@Param("accountId") UUID accountId);
}
