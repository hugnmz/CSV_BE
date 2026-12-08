package com.chosinhvien.backend.messaging.config;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({
        ChatProperties.class,
        PeerProperties.class,
        ChatAttachmentProperties.class
})
public class ChatPersistenceConfiguration {
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "app.chat.peer.turn-control-enabled", havingValue = "true")
    ThreadPoolTaskScheduler turnControlScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1); scheduler.setThreadNamePrefix("turn-control-"); return scheduler;
    }
    @Bean
    ThreadPoolTaskScheduler chatAuthScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1); scheduler.setThreadNamePrefix("chat-auth-"); return scheduler;
    }
    @Bean
    @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
    ThreadPoolTaskScheduler chatAttachmentScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1); scheduler.setThreadNamePrefix("chat-attachment-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true); scheduler.setAwaitTerminationSeconds(5);
        return scheduler;
    }
    @Bean
    ThreadPoolTaskScheduler chatOutboxScheduler() {
        // Tách luồng outbox khỏi scheduler heartbeat. Đợi tác vụ đang chạy trong giới hạn
        // khi tắt ứng dụng, tránh dừng process ngay giữa một lần dispatch.
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("chat-outbox-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(5);
        return scheduler;
    }

    // BeanPostProcessor static cấu hình timeout mà không inject sớm SimpMessagingTemplate
    // vào cấu hình WebSocket, tránh vòng phụ thuộc khi Spring đang tạo broker.
    @Bean
    static BeanPostProcessor chatMessagingTimeout() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (bean instanceof SimpMessagingTemplate template) {
                    template.setSendTimeout(1000);
                }
                return bean;
            }
        };
    }



}
