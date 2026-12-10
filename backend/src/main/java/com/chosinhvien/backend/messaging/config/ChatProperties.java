package com.chosinhvien.backend.messaging.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.chat")
public class ChatProperties {
    private boolean durableEnabled = true;
}
