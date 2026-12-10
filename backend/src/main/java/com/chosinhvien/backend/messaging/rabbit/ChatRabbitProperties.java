package com.chosinhvien.backend.messaging.rabbit;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.chat.rabbit")
public class ChatRabbitProperties {
    private boolean enabled = true;
    private int shards = 4;
    private int batchSize = 100;
    private long batchTimeoutMs = 500L;
    private long confirmTimeoutMs = 3000L;
}
