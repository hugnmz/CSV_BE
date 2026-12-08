package com.chosinhvien.backend.messaging.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;
import lombok.*;

/** Khóa ghép bảo đảm mỗi tài khoản chỉ có một mốc đọc trong một hội thoại. */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class ChatReadWatermarkId implements Serializable {
    private static final long serialVersionUID = 1L;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;
}
