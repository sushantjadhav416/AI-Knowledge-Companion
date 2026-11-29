package com.knowbuddy.document.service;

import com.knowbuddy.common.exception.DocumentProcessingException;
import com.knowbuddy.document.dto.ParsedDocument;
import com.knowbuddy.document.model.Document;
import com.knowbuddy.document.parser.DocumentParserFactory;
import com.knowbuddy.document.repository.DocumentRepository;
import com.knowbuddy.rag.IngestionPipeline;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

/**
 * Runs parse → ingest for a stored file on the "ingestionExecutor" thread pool and owns the
 * document's status transitions.
 *
 * This must be a separate bean from DocumentService: @Async works through Spring's proxy, so a
 * method called on "this" runs synchronously on the HTTP thread (which is what made uploads block).
 * It reads the file back from storage by id instead of keeping the MultipartFile, whose temporary
 * file is deleted as soon as the HTTP request finishes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentProcessingService {

    private static final int MAX_MESSAGE_CHARS = 990;

    private final DocumentRepository documentRepository;
    private final StorageService storageService;
    private final DocumentParserFactory parserFactory;
    private final IngestionPipeline ingestionPipeline;
    
    
    
    public DocumentProcessingService(DocumentRepository documentRepository, StorageService storageService,DocumentParserFactory parserFactory,IngestionPipeline ingestionPipeline)
    {
       this.documentRepository = documentRepository;
       this.storageService = storageService;
       this.parserFactory = parserFactory;
       this.ingestionPipeline = ingestionPipeline;
    }

    @Async("ingestionExecutor")
    public void process(UUID documentId,String storageKey) {
        long started = System.currentTimeMillis();
        Document document = documentRepository.findById(documentId).orElse(null);
        if (document == null) {
            //log.warn("Document {} disappeared before processing started", documentId);
       	System.out.println("Document {} disappeared before processing started"+ documentId);
            return;
        }

        try {
            document.markProcessing();
            documentRepository.save(document);

            //Path file = Paths.get(storageService.resolveAbsolutePath(document.getStorageKey()));
            Path file = storageService.resolveFile(storageKey); 
            ParsedDocument parsed = parserFactory.getParser(document.getFileType()).parse(file, document.getOriginalName());
//            log.info("Parsed '{}' ({}) in {} ms", document.getOriginalName(), document.getFileType(),
//                    System.currentTimeMillis() - started);
           System.out.println("Parsed '{}' ({}) in {} ms"+ document.getOriginalName()+ document.getFileType() + (System.currentTimeMillis() - started));
            IngestionPipeline.IngestionResult result = ingestionPipeline.ingest(document, parsed);

            document.markReady(result.chunkCount());
            document.setStatusMessage(result.note());
            documentRepository.save(document);
//            log.info("Document {} READY: {} chunks in {} ms", documentId, result.chunkCount(),System.currentTimeMillis() - started);
            System.out.println("Document {} READY: {} chunks in {} ms"+ documentId + result.chunkCount() + (System.currentTimeMillis() - started));

        } catch (Exception e) {
           // log.error("Processing failed for document {} ('{}')", documentId, document.getOriginalName(), e);
            System.out.println("Processing failed for document {} ('{}')"+ documentId + document.getOriginalName()+ e);
            document.markFailed();
            document.setStatusMessage(describe(e));
            documentRepository.save(document);
        }
    }

    /** Short, user-readable reason shown in the UI. */
    private static String describe(Throwable error) {
        Throwable cursor = error;
        while (cursor != null) {
            if (cursor instanceof DocumentProcessingException) return truncate(cursor.getMessage());
            cursor = cursor.getCause() == cursor ? null : cursor.getCause();
        }
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) root = root.getCause();
        String message = root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
        return truncate("Processing failed: " + message);
    }

    private static String truncate(String s) {
        return s.length() > MAX_MESSAGE_CHARS ? s.substring(0, MAX_MESSAGE_CHARS) + "..." : s;
    }
}
