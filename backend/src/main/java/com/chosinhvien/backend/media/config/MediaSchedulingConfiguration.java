package com.chosinhvien.backend.media.config;

import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** Dọn storage chậm không chặn outbox/watchdog và không dùng scheduler của chat/WebSocket. */
@Configuration
@EnableScheduling
public class MediaSchedulingConfiguration {
    @Bean("mediaScheduler")
    public ThreadPoolTaskScheduler mediaScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(3);
        scheduler.setThreadNamePrefix("media-scheduled-");
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        return scheduler;
    }
}