package com.chosinhvien.backend.messaging.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Sự kiện chờ phát. Lưu cùng transaction nghiệp vụ; worker phát sau commit và có thể phát lại.
 * Ánh xạ đúng schema Flyway hiện có; không dùng entity để tạo hoặc thay đổi bảng.
 * Các ID kỹ thuật được giữ dạng giá trị để không tải thêm quan hệ khi xử lý trạng thái.
 */
@Entity
@Table(name = "chat_event_outbox")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatEventOutbox {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recipient_id", nullable = false)
    private UUID recipientId;

    @Column(nullable = false, length = 32)
    private String destination;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
