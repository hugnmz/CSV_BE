package com.chosinhvien.backend.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
@EnableAsync
public class AsyncConfig {

    @Bean(name = "customThreadPool")
    public Executor threadPoolTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(10); // Số thread duy trì túc trực
        executor.setMaxPoolSize(50);  // Số thread tối đa khi bị ép tải
        executor.setQueueCapacity(100); // Hàng đợi chứa tác vụ chờ
        executor.setThreadNamePrefix("AsyncThread-");
        executor.initialize();
        return executor;
    }
}