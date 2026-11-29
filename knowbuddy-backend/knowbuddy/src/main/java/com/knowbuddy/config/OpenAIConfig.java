package com.knowbuddy.config;

import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Duration;

/**
 * OPTIMIZED OpenAIConfig
 *
 * Key changes vs original:
 *   - Embedding timeout: 120s → 180s
 *     With parallel batches the wall-clock time is shorter,
 *     but individual slow batches may still take 60-90s under load.
 *   - maxRetries: 3 → 2
 *     Faster failure detection — retrying a timed-out embedding call
 *     for 3x wastes more time than surfacing the error quickly.
 *   - logRequests/logResponses: false (avoids large embedding vector logs)
 */
@Slf4j
@Configuration
public class OpenAIConfig {

	@Value("${langchain4j.open-ai.chat-model.api-key}")
    private String apiKey;

    @Value("${langchain4j.open-ai.chat-model.model-name:gpt-4o}")
    private String chatModelName;

    @Value("${langchain4j.open-ai.chat-model.temperature:0.2}")
    private Double temperature;

    @Value("${langchain4j.open-ai.chat-model.max-tokens:2048}")
    private Integer maxTokens;

    @Value("${langchain4j.open-ai.embedding-model.model-name:text-embedding-3-small}")
    private String embeddingModelName;

    @Bean
    public EmbeddingModel embeddingModel() {
       // log.info("Initializing OpenAI Embedding Model — model={}, timeout=180s", embeddingModelName);
    	System.out.println("Initializing OpenAI Embedding Model — model="+embeddingModelName+", timeout=180s");
        return OpenAiEmbeddingModel.builder()
                .apiKey(apiKey)
                .modelName(embeddingModelName)
                .timeout(Duration.ofSeconds(180))  // Increased for parallel load
                .maxRetries(2)                      // Fail faster than 3 retries
                .logRequests(false)                 // Don't log 1536-dim vectors
                .logResponses(false)
                .build();
    }

    @Bean
    @Primary
    public OpenAiChatModel openAiChatModel() {
       // log.info("Initializing OpenAI Chat Model — model={}", chatModelName);
    	System.out.println("Initializing OpenAI Chat Model — model="+chatModelName);
        return OpenAiChatModel.builder()
                .apiKey(apiKey)
                .modelName(chatModelName)
                .temperature(temperature)
                .maxTokens(maxTokens)
                .timeout(Duration.ofSeconds(60))
                .build();
    }

    @Bean
    public OpenAiStreamingChatModel openAiStreamingChatModel() {
        return OpenAiStreamingChatModel.builder()
                .apiKey(apiKey)
                .modelName(chatModelName)
                .temperature(temperature)
                .maxTokens(maxTokens)
                .timeout(Duration.ofSeconds(90))
                .build();
    }
}
