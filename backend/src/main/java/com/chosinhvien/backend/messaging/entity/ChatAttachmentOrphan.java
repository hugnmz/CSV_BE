package com.chosinhvien.backend.messaging.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "chat_attachment_orphans") @Getter @NoArgsConstructor
public class ChatAttachmentOrphan {
    @Id @Column(length = 200) private String objectKey;
    @Column(nullable = false) private UUID attachmentId;
    @Column(nullable = false) private Instant createdAt;
}
