package com.chosinhvien.backend.messaging.config;

import com.chosinhvien.backend.messaging.rabbit.ChatRabbitProperties;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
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
        ChatRabbitProperties.class,
        PeerProperties.class,
        CallProperties.class,
        ChatAttachmentProperties.class
})
public class ChatPersistenceConfiguration {

    @Bean
    @ConditionalOnProperty(name = "app.chat.peer.turn-control-enabled", havingValue = "true")
    ThreadPoolTaskScheduler turnControlScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("turn-control-");
        return scheduler;
    }

    @Bean
    ThreadPoolTaskScheduler chatAuthScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("chat-auth-");
        return scheduler;
    }

    @Bean
    ThreadPoolTaskScheduler callSessionScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("call-session-");
        scheduler.setRemoveOnCancelPolicy(true);
        return scheduler;
    }

    @Bean
    @ConditionalOnProperty(name = "app.chat.attachments.enabled", havingValue = "true")
    ThreadPoolTaskScheduler chatAttachmentScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("chat-attachment-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(5);
        return scheduler;
    }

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
