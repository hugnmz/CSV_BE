package com.chosinhvien.backend.messaging.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;

/**
 * Xác nhận thực tế của thiết bị nhận; tách khỏi receipt DELIVERED của cơ chế cũ.
 * Ánh xạ đúng schema Flyway hiện có; không dùng entity để tạo hoặc thay đổi bảng.
 * Các ID kỹ thuật được giữ dạng giá trị để không tải thêm quan hệ khi xử lý trạng thái.
 */
@Entity
@Table(name = "chat_receipts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatReceiptState {
    @Id
    @Column(name = "message_id", nullable = false)
    private UUID messageId;

    @Column(name = "recipient_id", nullable = false)
    private UUID recipientId;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "read_at")
    private Instant readAt;
}
