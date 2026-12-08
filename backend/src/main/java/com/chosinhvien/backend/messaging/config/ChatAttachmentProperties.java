package com.chosinhvien.backend.messaging.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter @Setter
@ConfigurationProperties(prefix = "app.chat.attachments")
public class ChatAttachmentProperties {
    private boolean enabled;
    private String bucket = "chat-private";
    private String scannerHost = "127.0.0.1";
    private int scannerPort = 3310;
    private int scanTimeoutSeconds = 30;
    private long dailyBytes = 100L * 1024 * 1024;
    private int dailyFiles = 100;
}
