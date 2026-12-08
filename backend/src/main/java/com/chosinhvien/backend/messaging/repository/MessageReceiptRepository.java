package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.MessageReceipt;
import com.chosinhvien.backend.messaging.entity.MessageReceiptId;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface MessageReceiptRepository extends JpaRepository<MessageReceipt, MessageReceiptId> {
    // DELIVERED cũ chỉ lưu để tương thích; không chuyển thành xác nhận nhận thực tế ở bảng mới.
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO message_receipts(message_id, user_id, status, updated_at)
            VALUES (:messageId, :userId, 'DELIVERED', :updatedAt)
            ON CONFLICT (message_id, user_id) DO NOTHING
            """, nativeQuery = true)
    int importLegacy(@Param("messageId") UUID messageId, @Param("userId") UUID userId,
            @Param("updatedAt") Instant updatedAt);

}
