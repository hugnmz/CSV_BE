package com.chosinhvien.backend.media.entity;

import com.chosinhvien.backend.common.entity.BaseEntity;
import com.chosinhvien.backend.media.common.*;

import jakarta.persistence.*;

import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.UUID;

/** Phiên soạn thảo. Hết heartbeat/đóng form chỉ hủy các upload chưa binding. */
@Entity
@Table(name = "media_upload_sessions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class UploadSession extends BaseEntity {
    @Column(nullable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UploadPurpose purpose;

    private UUID conversationId;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private boolean closed;

    @Version private Long version;
}