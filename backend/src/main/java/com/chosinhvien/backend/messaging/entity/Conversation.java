package com.chosinhvien.backend.messaging.entity;

import com.chosinhvien.backend.auth.entity.User;
import com.chosinhvien.backend.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Entity
// Unique index cho cặp không phân biệt thứ tự được quản lý bằng Flyway V9.
@Table(name = "conversations")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class Conversation extends BaseEntity {
    // Giữ tên cột cũ để không đổi các FK/query/receipt; đây là hai người tham gia,
    // không còn mang ý nghĩa vai trò mua/bán hoặc liên kết với bài đăng.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "buyer_id", nullable = false)
    private User buyer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "seller_id", nullable = false)
    private User seller;
}
