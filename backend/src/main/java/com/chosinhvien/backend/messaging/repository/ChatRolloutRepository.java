package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.ChatRollout;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Chỉ đọc điều kiện cutover; không mở phương thức ghi cờ vận hành. */
public interface ChatRolloutRepository extends Repository<ChatRollout, Boolean> {
    @Query("select coalesce(max(case when r.enabled = true then 1 else 0 end), 0) = 1 from ChatRollout r where r.id = true")
    boolean isEnabled();

    // Catalog PostgreSQL không phải entity nghiệp vụ nên kiểm tra index bằng native query.
    // Thiếu, invalid hoặc không unique đều phải từ chối khởi động writer mới.
    @Query(value = """
            SELECT count(*) = 2 FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid
            WHERE c.relname IN ('uq_chat_identity', 'uq_chat_sequence') AND i.indisvalid AND i.indisunique
              AND i.indrelid = 'messages'::regclass
            """, nativeQuery = true)
    boolean hasValidUniqueIndexes();
}
