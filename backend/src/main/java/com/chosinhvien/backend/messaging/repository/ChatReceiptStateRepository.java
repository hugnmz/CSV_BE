package com.chosinhvien.backend.messaging.repository;

import com.chosinhvien.backend.messaging.entity.ChatReceiptState;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Truy cập entity bằng JPA; kiểm tra quyền, khóa hội thoại và cập nhật trạng thái nằm ở service. */
@Repository
public interface ChatReceiptStateRepository extends JpaRepository<ChatReceiptState, UUID> {
}
