package com.knowbuddy.document.service;

import com.knowbuddy.common.exception.DocumentNotFoundException;
import com.knowbuddy.common.exception.DocumentProcessingException;
import com.knowbuddy.document.dto.DocumentResponse;
import com.knowbuddy.document.dto.DocumentUploadResponse;
import com.knowbuddy.document.dto.ParsedDocument;
import com.knowbuddy.document.model.Document;
import com.knowbuddy.document.model.DocumentStatus;
import com.knowbuddy.document.model.FileType;
import com.knowbuddy.document.parser.DocumentParserFactory;
import com.knowbuddy.document.repository.DocumentChunkRepository;
import com.knowbuddy.document.repository.DocumentRepository;
import com.knowbuddy.rag.IngestionPipeline;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentService {
	
	private static final long MAX_FILE_BYTES = 50L * 1024 * 1024;

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final StorageService storageService;
    private final DocumentParserFactory parserFactory;
    private final IngestionPipeline ingestionPipeline;
    private final DocumentProcessingService processingService;
    
    public DocumentService(DocumentRepository documentRepository,DocumentChunkRepository chunkRepository,IngestionPipeline ingestionPipeline,StorageService storageService,DocumentParserFactory parserFactory,DocumentProcessingService processingService)
	{
		this.documentRepository = documentRepository;
		this.chunkRepository = chunkRepository;
		this.ingestionPipeline = ingestionPipeline;
		this.storageService = storageService;
		this.parserFactory = parserFactory;
		this.processingService = processingService;
	}

    private static final List<String> ALLOWED_TYPES = List.of(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "text/plain",
            "text/markdown"
    );

    // ── Upload ────────────────────────────────────────────────────────────────

    /**
     * FIX: Split into two separate transactions.
     *
     * Problem: When uploadDocument() and processAsync() share one @Transactional,
     * the Document row hasn't committed to PostgreSQL when the async ingestion
     * tries to insert document_chunks — causing FK violation.
     *
     * Solution:
     *   1. saveDocumentRecord()    → REQUIRES_NEW transaction → commits immediately
     *   2. processAsync()          → @Async, runs AFTER commit, own transaction
     *
     * This guarantees the documents row is committed before document_chunks insert.
     */
     // ── Upload ────────────────────────────────────────────────────────────────

    /**
     * Stores the file, records it (committed immediately: this method is deliberately not
     * @Transactional), then hands off to the async worker and returns. The HTTP request does
     * not wait for parsing or embedding; the client polls /status.
     */
    public DocumentUploadResponse uploadDocument(MultipartFile file) {
        validateFile(file);
        FileType fileType = FileType.fromFilename(file.getOriginalFilename());
        UUID documentId = null;

        String storageKey = storageService.upload(file, documentId);
        try {
        	Document document = new Document();
            
            document.setId(documentId);
            document.setOriginalName(file.getOriginalFilename());
            document.setStorageKey("");
            document.setFileType(fileType);
            document.setFileSizeBytes(file.getSize());
            document.setStatus(DocumentStatus.UPLOADING);
            Document saved = documentRepository.save(document);
            documentId = saved.getId();
            
//            documentRepository.save(Document.builder()
//                    .id(documentId)
//                    .originalName(file.getOriginalFilename())
//                    .storageKey(storageKey)
//                    .fileType(fileType)
//                    .fileSizeBytes(file.getSize())
//                    .status(DocumentStatus.UPLOADING)
//                    .build());
        } catch (RuntimeException e) {
            storageService.delete(storageKey); // don't leave an orphaned file behind
            throw e;
        }

        processingService.process(documentId,storageKey); // @Async via the Spring proxy: returns immediately
       // log.info("Upload accepted: id={}, name={}, type={}", documentId, file.getOriginalFilename(), fileType);
        System.out.println("Upload accepted: id={}, name={}, type={}"+documentId + file.getOriginalFilename() + fileType);
        
        DocumentUploadResponse documentUploadResponse = new DocumentUploadResponse();
        documentUploadResponse.setDocumentId(documentId);
        documentUploadResponse.setOriginalName(file.getOriginalFilename());
        documentUploadResponse.setFileType(fileType);
        documentUploadResponse.setFileSizeBytes(file.getSize());
        documentUploadResponse.setStatus(DocumentStatus.UPLOADING);
        documentUploadResponse.setMessage("Document uploaded. Processing started — poll /api/documents/{id}/status for updates.");

        return documentUploadResponse;
//        return DocumentUploadResponse.builder()
//                .documentId(documentId)
//                .originalName(file.getOriginalFilename())
//                .fileType(fileType)
//                .fileSizeBytes(file.getSize())
//                .status(DocumentStatus.UPLOADING)
//                .message("Document uploaded. Processing started — poll /api/v1/documents/"
//                        + documentId + "/status for updates.")
//                .build();
    }

    // ── Queries ───────────────────────────────────────────────────────────────

    public DocumentResponse getDocument(UUID id) {
        return toResponse(documentRepository.findById(id)
                .orElseThrow(() -> new DocumentNotFoundException(id.toString())));
    }

    public String getStorageKey(UUID id) {
        return documentRepository.findById(id)
                .orElseThrow(() -> new DocumentNotFoundException(id.toString()))
                .getStorageKey();
    }

    public List<DocumentResponse> getAllDocuments() {
        return documentRepository.findAllByOrderByCreatedAtDesc()
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    public List<DocumentResponse> getDocumentsByStatus(DocumentStatus status) {
        return documentRepository.findByStatusOrderByCreatedAtDesc(status)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    public List<DocumentResponse> searchDocuments(String keyword) {
        return documentRepository.searchByName(keyword)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    // ── Delete ────────────────────────────────────────────────────────────────

    @Transactional
    public void deleteDocument(UUID id) {
        Document doc = documentRepository.findById(id)
                .orElseThrow(() -> new DocumentNotFoundException(id.toString()));
        storageService.delete(doc.getStorageKey());
        chunkRepository.deleteByDocumentId(id);
        documentRepository.delete(doc);
       // log.info("Document deleted: id={}, name={}", id, doc.getOriginalName());
    }

    // ── Mapping / validation ──────────────────────────────────────────────────

    private DocumentResponse toResponse(Document doc) {
    	DocumentResponse documentResponse = new DocumentResponse();
    	
    	documentResponse.setId(doc.getId());
    	documentResponse.setOriginalName(doc.getOriginalName());
    	documentResponse.setFileType(doc.getFileType());
    	documentResponse.setFileSizeBytes(doc.getFileSizeBytes());
    	documentResponse.setStatus(doc.getStatus());
    	documentResponse.setChunkCount(doc.getChunkCount());
    	documentResponse.setSummary(doc.getSummary());
    	documentResponse.setTags(doc.getTags() != null ? Arrays.asList(doc.getTags()) : List.of());
    	documentResponse.setCreatedAt(doc.getCreatedAt());
    	documentResponse.setUpdatedAt(doc.getUpdatedAt());
    	
    	return documentResponse;
    }

    /** The extension decides the type (browsers report unreliable content types for csv/md). */
    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new DocumentProcessingException("Uploaded file is empty");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new DocumentProcessingException("File exceeds the 50 MB limit");
        }
        FileType.fromFilename(file.getOriginalFilename()); // throws with the supported list
    }
}