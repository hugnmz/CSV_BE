package com.chosinhvien.backend.messaging.entity;

import com.chosinhvien.backend.messaging.common.ChatAttachmentState;
import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "chat_attachments")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class ChatAttachment {
    @Id private UUID id;
    @Column(nullable = false) private UUID conversationId;
    @Column(nullable = false) private UUID ownerId;
    @Column(nullable = false, length = 255) private String filename;
    @Column(nullable = false, length = 100) private String declaredType;
    @Column(length = 100) private String contentType;
    @Column(nullable = false) private long sizeBytes;
    @Column(length = 64) private String sha256;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24)
    private ChatAttachmentState state;
    @Column(length = 200) private String objectKey;
    @Column(length = 500) private String thumbnailObjectKey;
    @Column(length = 200) private String objectVersion;
    @Column(length = 200) private String candidateKey;
    private UUID leaseToken;
    private Instant leaseUntil;
    @Column(nullable = false) private int scanAttempts;
    @Column(nullable = false) private Instant nextAttemptAt;
    @Column(nullable = false, updatable = false) private Instant createdAt;
    @Column(nullable = false) private Instant expiresAt;
    @Version private long version;
}
