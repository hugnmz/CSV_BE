package com.chosinhvien.backend.messaging.entity;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.*;

/**
 * Bộ đếm sequence của hội thoại. Service chỉ thay đổi sau khi đã khóa hàng hội thoại.
 * Ánh xạ đúng schema Flyway hiện có; không dùng entity để tạo hoặc thay đổi bảng.
 * Các ID kỹ thuật được giữ dạng giá trị để không tải thêm quan hệ khi xử lý trạng thái.
 */
@Entity
@Table(name = "chat_counters")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatCounter {
    @Id
    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "last_sequence", nullable = false)
    private long lastSequence;
}
