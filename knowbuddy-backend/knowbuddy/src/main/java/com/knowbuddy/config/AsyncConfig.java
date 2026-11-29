package com.knowbuddy.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * OPTIMIZED AsyncConfig
 *
 * Key changes vs original:
 *   - corePoolSize:  2 → 4  (handles more concurrent uploads)
 *   - maxPoolSize:   5 → 10 (burst capacity for large files)
 *   - queueCapacity: 50 → 25 (smaller queue = faster rejection feedback)
 *   - keepAliveSeconds: 60 → 30 (release threads faster when idle)
 *
 * These values are tuned for a single-node deployment handling
 * 10–50MB files with OpenAI + AstraDB as external services.
 * The bottleneck is I/O (API calls), not CPU, so more threads help.
 */
@Slf4j
@EnableAsync
@Configuration
public class AsyncConfig {

    @Bean(name = "ingestionExecutor")
    public Executor ingestionExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);           // Always-ready threads for immediate processing
        executor.setMaxPoolSize(10);            // Burst capacity for concurrent large uploads
        executor.setQueueCapacity(25);          // Queue before spinning up max threads
        executor.setThreadNamePrefix("ingest-");
        executor.setKeepAliveSeconds(30);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(120); // Wait up to 2 min for in-flight ingestion
        executor.initialize();

        //log.info("Ingestion thread pool initialized: core={}, max={}, queue={}",executor.getCorePoolSize(), executor.getMaxPoolSize(), executor.getQueueCapacity());

        return executor;
    }
}
