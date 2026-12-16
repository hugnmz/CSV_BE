package com.chosinhvien.backend.messaging.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter @Setter
@ConfigurationProperties(prefix = "app.chat.attachments")
public class ChatAttachmentProperties {
    private String bucket = "chat-private";
    private long dailyBytes = 100L * 1024 * 1024;
    private int dailyFiles = 100;
}
