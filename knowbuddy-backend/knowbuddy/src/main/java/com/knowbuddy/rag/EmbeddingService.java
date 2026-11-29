package com.knowbuddy.rag;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.*;
import java.util.stream.IntStream;

/**
 * OPTIMIZED EmbeddingService
 *
 * Key changes vs original:
 *   1. Batch size 20 → 100  (fewer API round trips)
 *   2. Removed 200ms sleep between batches (was adding 15+ seconds per doc)
 *   3. Parallel batch calls using CompletableFuture + ForkJoinPool
 *      → 75 serial API calls become ~15 parallel calls (5 concurrent threads)
 *   4. Result order preserved via indexed collection
 *
 * Expected improvement: embedding phase 8-12 min → 30-60 sec for 1500 chunks
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmbeddingService {

    private final EmbeddingModel embeddingModel;
    
    public EmbeddingService(EmbeddingModel embeddingModel)
    {
    	this.embeddingModel = embeddingModel;
    }

    // FIX 1: Increased from 20 → 100 (OpenAI allows up to 2048)
    // Fewer round trips = less network latency overhead
    private static final int BATCH_SIZE = 100;

    // FIX 2: Max concurrent embedding calls to OpenAI
    // 5 concurrent = good balance of speed vs rate limiting
    private static final int MAX_CONCURRENT_BATCHES = 5;

    public float[] embed(String text) {
        return embeddingModel.embed(text).content().vector();
    }

    /**
     * FIX 3: Parallel batch embedding using CompletableFuture.
     * Batches are submitted concurrently up to MAX_CONCURRENT_BATCHES.
     * Results are collected in order to preserve chunk-to-vector alignment.
     */
    public List<Embedding> embedAll(List<TextSegment> segments) {
        if (segments.isEmpty()) return List.of();

        // Split into batches
        List<List<TextSegment>> batches = partition(segments, BATCH_SIZE);
        int totalBatches = batches.size();

        //log.info("Embedding {} segments in {} batches of up to {} — {} concurrent", segments.size(), totalBatches, BATCH_SIZE, MAX_CONCURRENT_BATCHES);

        // Use a bounded thread pool to avoid hammering OpenAI rate limits
        ExecutorService executor = Executors.newFixedThreadPool(MAX_CONCURRENT_BATCHES);

        try {
            // Submit all batches as futures — indexed so we can preserve order
            List<CompletableFuture<BatchResult>> futures = new ArrayList<>();
            for (int i = 0; i < batches.size(); i++) {
                final int idx   = i;
                final List<TextSegment> batch = batches.get(i);

                CompletableFuture<BatchResult> future = CompletableFuture.supplyAsync(() -> {
                   // log.debug("Embedding batch {}/{} ({} segments)", idx + 1, totalBatches, batch.size());
                    Response<List<Embedding>> response = embeddingModel.embedAll(batch);
                    return new BatchResult(idx, response.content());
                }, executor);

                futures.add(future);;
            }

            // Wait for all, collect ordered results
            List<Embedding> ordered = new ArrayList<>(Collections.nCopies(batches.size(), null));
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

            List<Embedding> result = new ArrayList<>();
            for (CompletableFuture<BatchResult> f : futures) {
                result.addAll(f.join().embeddings());
            }

            //log.info("Parallel embedding complete — {} vectors produced from {} batches",result.size(), totalBatches);
            
            return result;

        } finally {
            executor.shutdown();
        }
    }

    public List<Embedding> embedTexts(List<String> texts) {
        return embedAll(texts.stream().map(TextSegment::from).toList());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private <T> List<List<T>> partition(List<T> list, int size) {
        List<List<T>> parts = new ArrayList<>();
        for (int i = 0; i < list.size(); i += size) {
            parts.add(list.subList(i, Math.min(i + size, list.size())));
        }
        return parts;
    }

    private record BatchResult(int index, List<Embedding> embeddings) {}
}
