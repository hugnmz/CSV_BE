package com.chosinhvien.backend.media.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.util.concurrent.*;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(MediaUploadProperties.class)
@ConditionalOnProperty(name = "app.media.enabled", havingValue = "true")
public class MediaUploadConfiguration {
    @Bean("mediaClock")
    public Clock mediaClock() {
        return Clock.systemUTC();
    }

    // Pool riêng: heartbeat không nằm trên thread FFmpeg đang chờ tiến trình hoàn tất.
    @Bean(name = "mediaTimers", destroyMethod = "shutdownNow")
    public ScheduledExecutorService mediaTimers() {
        return Executors.newScheduledThreadPool(3);
    }
}