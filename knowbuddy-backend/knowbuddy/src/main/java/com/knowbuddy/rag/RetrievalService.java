package com.knowbuddy.rag;

import com.knowbuddy.document.repository.DocumentRepository;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Semantic retrieval over every ingested file type.
 *
 * The AstraDB store used here has no metadata filter, so two things are done after the vector
 * query: (1) matches are restricted to the requested document, and (2) matches whose document
 * no longer exists in PostgreSQL are dropped, because deleting a document does not remove its
 * vectors from AstraDB. To keep enough results after filtering, more candidates are fetched
 * than requested (knowbuddy.rag.over-fetch-factor).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetrievalService {

    private static final int MAX_CANDIDATES = 100;

    private final EmbeddingStore<TextSegment> embeddingStore;
    private final EmbeddingModel embeddingModel;
    private final DocumentRepository documentRepository;
    
    public RetrievalService(EmbeddingStore<TextSegment> embeddingStore,EmbeddingModel embeddingModel,DocumentRepository documentRepository)
    {
    	this.embeddingStore = embeddingStore;
    	this.embeddingModel = embeddingModel;
    	this.documentRepository = documentRepository;
    }

    @Value("${knowbuddy.rag.max-results:5}")
    private int maxResults;

    @Value("${knowbuddy.rag.min-score:0.70}")
    private double minScore;

    @Value("${knowbuddy.rag.over-fetch-factor:3}")
    private int overFetchFactor;

    public List<EmbeddingMatch<TextSegment>> retrieve(String query) {
        return retrieve(query, maxResults, minScore, null);
    }

    public List<EmbeddingMatch<TextSegment>> retrieve(String query, String documentId) {
        return retrieve(query, maxResults, minScore, documentId);
    }

    public List<EmbeddingMatch<TextSegment>> retrieve(String query, int topK, double scoreThreshold, String documentId) {
        Embedding queryEmbedding = embeddingModel.embed(query).content();
        int candidates = Math.min(Math.max(topK * Math.max(1, overFetchFactor), topK), MAX_CANDIDATES);

        List<EmbeddingMatch<TextSegment>> raw = embeddingStore.findRelevant(queryEmbedding, candidates, scoreThreshold);

        Set<String> liveIds = existingDocumentIds(raw);
        boolean scoped = documentId != null && !documentId.isBlank();

        List<EmbeddingMatch<TextSegment>> kept = new ArrayList<>();
        for (EmbeddingMatch<TextSegment> m : raw) {
            String id = m.embedded().metadata("documentId");
            if (id == null || !liveIds.contains(id)) continue;
            if (scoped && !documentId.equals(id)) continue;
            kept.add(m);
            if (kept.size() == topK) break;
        }
       // log.debug("Retrieval: {} candidates -> {} kept (scope={})", raw.size(), kept.size(), scoped ? documentId : "all");
        return kept;
    }

    private Set<String> existingDocumentIds(List<EmbeddingMatch<TextSegment>> matches) {
        Set<UUID> ids = new HashSet<>();
        for (EmbeddingMatch<TextSegment> m : matches) {
            String id = m.embedded().metadata("documentId");
            if (id == null) continue;
            try { ids.add(UUID.fromString(id)); } catch (IllegalArgumentException ignored) { }
        }
        if (ids.isEmpty()) return Set.of();
        return documentRepository.findAllById(ids).stream()
                .map(d -> d.getId().toString())
                .collect(Collectors.toSet());
    }

    // ── Context formatting (shared by chat and any other consumer) ────────────

    /** Human-readable origin of a chunk, e.g. [sales.xlsx | sheet "Q1" | rows 40–52]. */
    public static String sourceLabel(TextSegment segment) {
        String doc = segment.metadata("documentName");
        String type = segment.metadata("sourceType");
        StringBuilder sb = new StringBuilder("[").append(doc != null ? doc : "document");

        if (ChunkingService.TYPE_ROWS.equals(type) || ChunkingService.TYPE_PROFILE.equals(type)) {
            String sheet = segment.metadata("sheetName");
            if (sheet != null && !sheet.equals(doc)) sb.append(" | sheet \"").append(sheet).append('"');
            if (ChunkingService.TYPE_PROFILE.equals(type)) {
                sb.append(" | dataset profile");
            } else {
                sb.append(" | rows ").append(segment.metadata("rowStart"))
                        .append('–').append(segment.metadata("rowEnd"));
            }
        } else {
            String page = segment.metadata("pageNumber");
            if (page != null) sb.append(" | p.").append(page);
        }
        return sb.append(']').toString();
    }

    public static String buildContext(List<EmbeddingMatch<TextSegment>> matches) {
        if (matches.isEmpty()) return "No relevant context found in the uploaded files.";
        return matches.stream()
                .map(m -> sourceLabel(m.embedded()) + "\n" + m.embedded().text())
                .collect(Collectors.joining("\n\n---\n\n"));
    }
}
