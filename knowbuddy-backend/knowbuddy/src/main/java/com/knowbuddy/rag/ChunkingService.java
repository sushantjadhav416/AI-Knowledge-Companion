package com.knowbuddy.rag;

import com.knowbuddy.document.dto.ParsedDocument;
import com.knowbuddy.document.tabular.TableData;
import com.knowbuddy.document.tabular.TabularChunker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Splits a parsed file into chunks. Prose is split by size with overlap, preferring paragraph,
 * then sentence, then word boundaries. Tables are never split mid-row: see TabularChunker.
 */
@Slf4j
@Service
public class ChunkingService {

    public static final String TYPE_TEXT = "TEXT";
    public static final String TYPE_ROWS = "TABLE_ROWS";
    public static final String TYPE_PROFILE = "TABLE_PROFILE";

    private static final int MIN_CHUNK_LENGTH = 50;

    @Value("${knowbuddy.rag.chunk-size:1000}")
    private int chunkSize;

    @Value("${knowbuddy.rag.chunk-overlap:150}")
    private int chunkOverlap;

    @Value("${knowbuddy.rag.table-chunk-size:1200}")
    private int tableChunkSize;

    @Value("${knowbuddy.ingestion.max-chunks-per-document:8000}")
    private int maxChunks;

    public ChunkingResult chunk(ParsedDocument parsed) {
        List<String> notes = new ArrayList<>();
        List<RawChunk> chunks = parsed.isTabular() ? chunkTables(parsed, notes) : chunkText(parsed);

        if (chunks.size() > maxChunks) {
            notes.add("Only the first " + count(maxChunks) + " of " + count(chunks.size())
                    + " chunks were indexed; content after that is not searchable.");
            chunks = new ArrayList<>(chunks.subList(0, maxChunks));
        }
       // log.info("Chunked '{}' into {} chunks ({})", parsed.getFileName(), chunks.size(), parsed.isTabular() ? "tabular" : "text");
        System.out.println("Chunked "+parsed.getFileName()+" into "+chunks.size()+"{} chunks "+(parsed.isTabular() ? "tabular" : "text"));
        return new ChunkingResult(chunks, notes);
    }

    // ── Tables ────────────────────────────────────────────────────────────────

    private List<RawChunk> chunkTables(ParsedDocument parsed, List<String> notes) {
        TabularChunker chunker = new TabularChunker(tableChunkSize);
        List<RawChunk> out = new ArrayList<>();
        int sheetIndex = 0;
        for (TableData table : parsed.getTables()) {
            sheetIndex++;
            for (TabularChunker.TableChunk tc : chunker.chunk(parsed.getFileName(), table)) {
            	
            	 RawChunk rawChunk = new RawChunk();
                 rawChunk.setText(tc.text());
                 rawChunk.setPageNumber(sheetIndex);
                 rawChunk.setChunkIndexWithinPage(out.size());
                 rawChunk.setSourceType(tc.kind() == TabularChunker.Kind.PROFILE ? TYPE_PROFILE : TYPE_ROWS);
                 rawChunk.setSheetName(tc.sheetName());
                 rawChunk.setRowStart(tc.rowStart());
                 rawChunk.setRowEnd(tc.rowEnd());
                 
//                out.add(RawChunk.builder()
//                        .text(tc.text())
//                        .pageNumber(sheetIndex)
//                        .chunkIndexWithinPage(out.size())
//                        .sourceType(tc.kind() == TabularChunker.Kind.PROFILE ? TYPE_PROFILE : TYPE_ROWS)
//                        .sheetName(tc.sheetName())
//                        .rowStart(tc.rowStart())
//                        .rowEnd(tc.rowEnd())
//                        .build());
            }
            if (table.isTruncated()) {
                String where = table.name().equals(parsed.getFileName()) ? "" : "Sheet \"" + table.name() + "\": ";
                notes.add(where + "indexed the first " + count(table.rows().size()) + " of "
                        + count(table.totalRows()) + " rows.");
            }
        }
        return out;
    }

    // ── Prose ─────────────────────────────────────────────────────────────────

    private List<RawChunk> chunkText(ParsedDocument parsed) {
        List<RawChunk> result = new ArrayList<>();
        List<String> pageTexts = parsed.getPageTexts();
        if (pageTexts == null) return result;

        for (int pageIdx = 0; pageIdx < pageTexts.size(); pageIdx++) {
            String pageText = pageTexts.get(pageIdx).trim();
            if (pageText.isBlank()) continue;

            List<String> pageChunks = splitWithOverlap(pageText, chunkSize, chunkOverlap);
            for (int i = 0; i < pageChunks.size(); i++) {
            	 RawChunk rawChunk = new RawChunk();
                 rawChunk.setText(pageChunks.get(i));
                 rawChunk.setPageNumber(pageIdx + 1);
                 rawChunk.setChunkIndexWithinPage(i);
                 rawChunk.setSourceType(TYPE_TEXT);
                 
                 
                result.add(rawChunk);
            }
        }
        return result;
    }

    private List<String> splitWithOverlap(String text, int size, int overlap) {
        List<String> chunks = new ArrayList<>();
        if (text.length() <= size) {
            if (text.length() >= MIN_CHUNK_LENGTH) chunks.add(text);
            return chunks;
        }

        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + size, text.length());
            if (end < text.length()) {
                int paraBreak = text.lastIndexOf("\n\n", end);
                if (paraBreak > start + size / 2) {
                    end = paraBreak;
                } else {
                    int sentBreak = lastIndexOfAny(text, new char[]{'.', '!', '?'}, start, end);
                    if (sentBreak > start + size / 2) {
                        end = sentBreak + 1;
                    } else {
                        int wordBreak = text.lastIndexOf(' ', end);
                        if (wordBreak > start) end = wordBreak;
                    }
                }
            }
            String chunk = text.substring(start, end).trim();
            if (chunk.length() >= MIN_CHUNK_LENGTH) chunks.add(chunk);
            if (end >= text.length()) break;
            start = Math.max(start + 1, end - overlap);
        }
        return chunks;
    }

    private int lastIndexOfAny(String text, char[] chars, int from, int to) {
        for (int i = Math.min(to, text.length() - 1); i >= from; i--) {
            for (char c : chars) {
                if (text.charAt(i) == c) return i;
            }
        }
        return -1;
    }

    private static String count(long n) {
        return String.format(Locale.US, "%,d", n);
    }

    // ── Types ─────────────────────────────────────────────────────────────────

    /** sheetName/rowStart/rowEnd are only meaningful when sourceType is not TEXT. */
    @lombok.Builder
    @lombok.Data
    public static class RawChunk {
        private String text;
        private int pageNumber;
        private int chunkIndexWithinPage;
        private String sourceType;
        private String sheetName;
        private long rowStart;
        private long rowEnd;
		public String getText() {
			return text;
		}
		public void setText(String text) {
			this.text = text;
		}
		public int getPageNumber() {
			return pageNumber;
		}
		public void setPageNumber(int pageNumber) {
			this.pageNumber = pageNumber;
		}
		public int getChunkIndexWithinPage() {
			return chunkIndexWithinPage;
		}
		public void setChunkIndexWithinPage(int chunkIndexWithinPage) {
			this.chunkIndexWithinPage = chunkIndexWithinPage;
		}
		public String getSourceType() {
			return sourceType;
		}
		public void setSourceType(String sourceType) {
			this.sourceType = sourceType;
		}
		public String getSheetName() {
			return sheetName;
		}
		public void setSheetName(String sheetName) {
			this.sheetName = sheetName;
		}
		public long getRowStart() {
			return rowStart;
		}
		public void setRowStart(long rowStart) {
			this.rowStart = rowStart;
		}
		public long getRowEnd() {
			return rowEnd;
		}
		public void setRowEnd(long rowEnd) {
			this.rowEnd = rowEnd;
		}
        
        
    }

    public record ChunkingResult(List<RawChunk> chunks, List<String> notes) {}
}
