package com.chosinhvien.backend.messaging.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * Cờ chuyển writer do vận hành quản lý. Ứng dụng chỉ đọc, không tự kích hoạt cutover.
 * Ánh xạ đúng schema Flyway hiện có; không dùng entity để tạo hoặc thay đổi bảng.
 * Các ID kỹ thuật được giữ dạng giá trị để không tải thêm quan hệ khi xử lý trạng thái.
 */
@Entity
@Table(name = "chat_rollout")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatRollout {
    @Id
    private Boolean id;

    @Column(nullable = false)
    private boolean enabled;
}
