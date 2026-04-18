package com.fuzentrix.backend.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

@Configuration
@EnableAsync
@Slf4j
public class AsyncConfig {

    @Bean("mediaUploadExecutor")
    public Executor mediaUploadExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(10);
        executor.setMaxPoolSize(25);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("media-upload-");
        executor.setRejectedExecutionHandler((r, e) -> {
            log.warn("Upload queue full — rejecting task. Active={}, Queue={}", e.getActiveCount(), e.getQueue().size());
            throw new RejectedExecutionException("Upload service is busy — try again later");
        });
        executor.initialize();
        return executor;
    }
}
