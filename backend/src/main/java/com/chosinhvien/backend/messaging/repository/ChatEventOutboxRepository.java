package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.ChatEventOutbox;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ChatEventOutboxRepository extends JpaRepository<ChatEventOutbox, Long> {
    /**
     * Giữ native query vì SKIP LOCKED là đặc tính PostgreSQL cần cho nhiều dispatcher.
     * JPA vẫn quản lý entity, kết nối và transaction. Khóa tồn tại đến hết transaction service;
     * dispatcher khác bỏ qua hàng đang bị khóa thay vì cùng phát một sự kiện.
     */
    @Query(value = """
            SELECT * FROM chat_event_outbox
            WHERE next_attempt_at <= CURRENT_TIMESTAMP
            ORDER BY next_attempt_at, id LIMIT :limit FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<ChatEventOutbox> findDueForUpdate(@Param("limit") int limit);
}
