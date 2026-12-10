package com.chosinhvien.backend.messaging.config;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.chat.call")
public class CallProperties {
    private boolean enabled = false;
    private boolean directDefault = true;
    private Duration ringingTimeout = Duration.ofSeconds(30);
    private Duration maxDuration = Duration.ofMinutes(60);
    private int maxConcurrentCalls = 2000;
    private int invitesPerMinute = 6;
}
