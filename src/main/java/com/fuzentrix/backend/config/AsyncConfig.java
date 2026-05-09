package com.fuzentrix.backend.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
@EnableAsync
@EnableScheduling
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

    @Bean("videoProcessingExecutor")
    public Executor videoProcessingExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        // Minimum 2 core / 4 max: process() holds one thread while streamingUpload needs another.
        // On 1-2 CPU VMs the division alone would give 0-1, causing a deadlock.
        int cpus = Runtime.getRuntime().availableProcessors();
        executor.setCorePoolSize(Math.max(2, cpus / 2));
        executor.setMaxPoolSize(Math.max(4, cpus));
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("video-transcode-");
        // AbortPolicy throws RejectedExecutionException → mapped to HTTP 429 in GlobalExceptionHandler
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }

    @Bean("mailExecutor")
    public Executor mailExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("mail-");
        executor.initialize();
        return executor;
    }
}
