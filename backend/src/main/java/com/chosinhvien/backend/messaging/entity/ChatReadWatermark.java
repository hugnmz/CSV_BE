package com.chosinhvien.backend.messaging.entity;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

/**
 * Mốc đọc chung cho một tài khoản trong hội thoại; service chỉ cho phép mốc này tăng.
 * Ánh xạ đúng schema Flyway hiện có; không dùng entity để tạo hoặc thay đổi bảng.
 * Các ID kỹ thuật được giữ dạng giá trị để không tải thêm quan hệ khi xử lý trạng thái.
 */
@Entity
@Table(name = "chat_read_watermarks")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatReadWatermark {
    @EmbeddedId
    private ChatReadWatermarkId id;

    @Column(name = "sequence_number", nullable = false)
    private long sequenceNumber;

    @Column(name = "read_at", nullable = false)
    private Instant readAt;
}
