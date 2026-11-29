package com.knowbuddy.rag;

//import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.log;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.stereotype.Service;

import com.knowbuddy.common.exception.DocumentProcessingException;
import com.knowbuddy.document.dto.ParsedDocument;
import com.knowbuddy.document.model.Document;
import com.knowbuddy.document.model.DocumentChunk;
import com.knowbuddy.document.repository.DocumentChunkRepository;
import com.knowbuddy.document.repository.DocumentRepository;

import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * OPTIMIZED IngestionPipeline
 *
 * Key changes vs original:
 *   1. AstraDB batch size 50 → 100 (fewer round trips)
 *   2. AstraDB inserts run in parallel (CompletableFuture, 4 concurrent)
 *   3. PostgreSQL chunk records batched in one saveAll() call (unchanged, already fast)
 *   4. Timing logs added so you can see exactly where time is spent
 *
 * Expected improvement: AstraDB insert phase 1-3 min → 15-30 sec
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IngestionPipeline {
	
	private static final int ASTRA_BATCH_SIZE = 100;
    private static final int ASTRA_CONCURRENT = 4;
    private static final int DB_BATCH_SIZE = 500;

    private final ChunkingService chunkingService;
    private final EmbeddingService embeddingService;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final DocumentChunkRepository chunkRepository;
    private final DocumentRepository documentRepository;
    
    public IngestionPipeline(ChunkingService chunkingServiceObj,EmbeddingService embeddingServiceObj,DocumentChunkRepository chunkRepositoryObj,DocumentRepository documentRepositoryObj,EmbeddingStore<TextSegment> embeddingStore)
    {
 	this.chunkingService = chunkingServiceObj;
 	this.embeddingService = embeddingServiceObj;
 	this.embeddingStore = embeddingStore;
 	this.chunkRepository = chunkRepositoryObj;
 	this.documentRepository = documentRepositoryObj ;  
    }

    
    public record IngestionResult(int chunkCount, String note) {}

    public IngestionResult ingest(Document document, ParsedDocument parsed) {
        long t0 = System.currentTimeMillis();

        ChunkingService.ChunkingResult chunking = chunkingService.chunk(parsed);
        List<ChunkingService.RawChunk> rawChunks = chunking.chunks();
        if (rawChunks.isEmpty()) {
            throw new DocumentProcessingException("No searchable content was found in this file. "
                    + "It may be empty, or a scanned PDF with no text layer.");
        }

        List<TextSegment> segments = new ArrayList<>(rawChunks.size());
        for (int i = 0; i < rawChunks.size(); i++) {
            ChunkingService.RawChunk raw = rawChunks.get(i);
            Metadata meta = new Metadata();
            meta.add("documentId", document.getId().toString());
            meta.add("documentName", document.getOriginalName());
            meta.add("pageNumber", String.valueOf(raw.getPageNumber()));
            meta.add("chunkIndex", String.valueOf(i));
            meta.add("sourceType", raw.getSourceType());
            if (!ChunkingService.TYPE_TEXT.equals(raw.getSourceType())) {
                meta.add("sheetName", raw.getSheetName());
                meta.add("rowStart", String.valueOf(raw.getRowStart()));
                meta.add("rowEnd", String.valueOf(raw.getRowEnd()));
            }
            segments.add(TextSegment.from(raw.getText(), meta));
        }

        long t1 = System.currentTimeMillis();
        List<Embedding> embeddings = embeddingService.embedAll(segments);
      //  log.info("Embedded {} chunks in {} ms", embeddings.size(), System.currentTimeMillis() - t1);

        long t2 = System.currentTimeMillis();
        List<String> vectorIds = addToAstraParallel(embeddings, segments);
        //log.info("Stored {} vectors in AstraDB in {} ms", vectorIds.size(), System.currentTimeMillis() - t2);

        List<DocumentChunk> entities = new ArrayList<>(rawChunks.size());
        for (int i = 0; i < rawChunks.size(); i++) {
            ChunkingService.RawChunk raw = rawChunks.get(i);
            DocumentChunk documentChunk = new DocumentChunk();
            documentChunk.setDocument(document);
            documentChunk.setVectorId(vectorIds.get(i));
            documentChunk.setChunkIndex(i);
            documentChunk.setChunkText(raw.getText());
            documentChunk.setPageNumber(raw.getPageNumber());
            documentChunk.setTokenCount(estimateTokenCount(raw.getText()));
            entities.add(documentChunk);
        }
        for (List<DocumentChunk> batch : partition(entities, DB_BATCH_SIZE)) {
            chunkRepository.saveAll(batch);
        }

        //log.info("Ingestion finished: id={}, chunks={}, total={} ms",document.getId(), rawChunks.size(), System.currentTimeMillis() - t0);

        String note = chunking.notes().isEmpty() ? null : String.join(" ", chunking.notes());
        return new IngestionResult(rawChunks.size(), note);
    }

    /** Batches are inserted in small concurrent windows; vector ids are returned in chunk order. */
    private List<String> addToAstraParallel(List<Embedding> embeddings, List<TextSegment> segments) {
        List<List<Embedding>> embBatches = partition(embeddings, ASTRA_BATCH_SIZE);
        List<List<TextSegment>> segBatches = partition(segments, ASTRA_BATCH_SIZE);
        List<String> allIds = new ArrayList<>(embeddings.size());

        ExecutorService executor = Executors.newFixedThreadPool(ASTRA_CONCURRENT);
        try {
            for (int window = 0; window < embBatches.size(); window += ASTRA_CONCURRENT) {
                int end = Math.min(window + ASTRA_CONCURRENT, embBatches.size());
                List<CompletableFuture<List<String>>> futures = new ArrayList<>();
                for (int i = window; i < end; i++) {
                    List<Embedding> eb = embBatches.get(i);
                    List<TextSegment> sb = segBatches.get(i);
                    futures.add(CompletableFuture.supplyAsync(() -> embeddingStore.addAll(eb, sb), executor));
                }
                for (CompletableFuture<List<String>> f : futures) allIds.addAll(f.join()); // in order
            }
        } finally {
            executor.shutdown();
        }
        return allIds;
    }

    private static <T> List<List<T>> partition(List<T> list, int size) {
        List<List<T>> parts = new ArrayList<>();
        for (int i = 0; i < list.size(); i += size) {
            parts.add(list.subList(i, Math.min(i + size, list.size())));
        }
        return parts;
    }
    private int estimateTokenCount(String text) {
        return text.length() / 4;
    }

    private record IndexedIds(int index, List<String> ids) {}
}
