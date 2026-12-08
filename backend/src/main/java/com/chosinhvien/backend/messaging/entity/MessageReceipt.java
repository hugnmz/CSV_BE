package com.chosinhvien.backend.messaging.entity;

import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.messaging.common.MessageReceiptStatus;
import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(name = "message_receipts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EntityListeners(AuditingEntityListener.class)
public class MessageReceipt {

    @EmbeddedId
    private MessageReceiptId id;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("messageId")
    @JoinColumn(name = "message_id")
    private Message message;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("userId")
    @JoinColumn(name = "user_id")
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private MessageReceiptStatus status = MessageReceiptStatus.DELIVERED;

    @LastModifiedDate
    @Column(name = "updated_at")
    private Instant updatedAt;
}
