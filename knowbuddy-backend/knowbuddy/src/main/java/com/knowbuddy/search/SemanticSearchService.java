package com.knowbuddy.search;

import com.knowbuddy.rag.RetrievalService;
import com.knowbuddy.search.dto.SearchRequest;
import com.knowbuddy.search.dto.SearchResult;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/** Vector search over all file types; document scoping happens inside RetrievalService. */
@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticSearchService {

    private final RetrievalService retrievalService;
    
    public SemanticSearchService(RetrievalService retrievalService)
    {    	
    	this.retrievalService = retrievalService;
    }

    public List<SearchResult> search(SearchRequest request) {
        List<EmbeddingMatch<TextSegment>> matches = retrievalService.retrieve(
                request.getQuery(), request.getTopK(), request.getMinScore(), request.getDocumentId());

        List<SearchResult> results = matches.stream()
                .map(this::toSearchResult)
                .sorted(Comparator.comparingDouble(SearchResult::getScore).reversed())
                .collect(Collectors.toList());

      //  log.info("Semantic search '{}' -> {} results", request.getQuery(), results.size());
        System.out.println("Semantic search '"+request.getQuery()+"' -> "+results.size()+"results");
        return results;
    }

    private SearchResult toSearchResult(EmbeddingMatch<TextSegment> match) {
        TextSegment segment = match.embedded();
        
        SearchResult searchResult = new SearchResult();
        
        searchResult.setChunkText(segment.text());
        searchResult.setScore(match.score());
        searchResult.setDocumentId(segment.metadata().get("documentId"));
        searchResult.setDocumentName(segment.metadata().get("documentName"));
        searchResult.setPageNumber(segment.metadata().get("pageNumber"));
        searchResult.setChunkIndex(segment.metadata().get("chunkIndex"));
        
        return searchResult;
//        return SearchResult.builder()
//                .chunkText(s.text())
//                .score(match.score())
//                .documentId(s.metadata().getString("documentId"))
//                .documentName(s.metadata().getString("documentName"))
//                .pageNumber(s.metadata().getString("pageNumber"))
//                .chunkIndex(s.metadata().getString("chunkIndex"))
//                .sourceType(s.metadata().getString("sourceType"))
//                .sheetName(s.metadata().getString("sheetName"))
//                .rowStart(toLong(s.metadata().getString("rowStart")))
//                .rowEnd(toLong(s.metadata().getString("rowEnd")))
//                .build();
    }

    private static Long toLong(String v) {
        try { return v == null ? null : Long.valueOf(v); } catch (NumberFormatException e) { return null; }
    }
}
