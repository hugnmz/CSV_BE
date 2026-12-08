package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.ChatAttachmentOrphan;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;

public interface ChatAttachmentOrphanRepository extends JpaRepository<ChatAttachmentOrphan, String> {
    @Modifying
    @Query(value = "INSERT INTO chat_attachment_orphans(object_key,attachment_id) VALUES (:key,:attachment) ON CONFLICT DO NOTHING", nativeQuery = true)
    void enqueue(@Param("key") String key, @Param("attachment") UUID attachment);

    @Transactional(readOnly = true)
    List<ChatAttachmentOrphan> findFirst8ByOrderByCreatedAtAsc();
}
