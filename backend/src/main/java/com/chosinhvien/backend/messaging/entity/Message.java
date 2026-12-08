package com.chosinhvien.backend.messaging.entity;

import com.chosinhvien.backend.auth.entity.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Entity JPA lưu bản tin chính thức trong PostgreSQL. clientMessageId dùng chống retry trùng,
 * sequenceNumber dùng sắp thứ tự trong hội thoại. Tin lịch sử có thể chưa có clientMessageId;
 * không tự gán UUID mới rồi coi đó là identity gốc của client cũ.
 */
@Entity
@Table(name = "messages")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EntityListeners(AuditingEntityListener.class)
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private User sender;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "sequence_number", nullable = false)
    private Long sequenceNumber;

    // UUID do frontend tạo một lần cho mỗi tin, giữ nguyên khi retry. NULL được giữ cho dữ liệu cũ.
    @Column(name = "client_message_id")
    private UUID clientMessageId;

    @Column(name = "attachment_id")
    private UUID attachmentId;

    // Giai đoạn hiện tại chỉ gửi TEXT; trường kind/metadata chuẩn bị contract mở rộng về sau.
    @Builder.Default
    @Column(nullable = false, length = 20)
    private String kind = "TEXT";

    @Builder.Default
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String metadata = "{\"version\":1}";

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;
}
