package com.chosinhvien.backend.messaging.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cấu hình chat có kiểu rõ ràng. durableEnabled mặc định false để việc thêm schema
 * không tự động chuyển writer khi dữ liệu và stream cũ chưa được đối chiếu.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.chat")
public class ChatProperties {
    private boolean durableEnabled;
}
