package com.knowbuddy.document.parser;

import com.knowbuddy.common.exception.DocumentProcessingException;
import com.knowbuddy.document.dto.ParsedDocument;
import com.knowbuddy.document.model.FileType;
import com.knowbuddy.document.tabular.CsvTableReader;
import com.knowbuddy.document.tabular.TableData;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;

/** Parses .csv and .tsv files into a single table (encoding and delimiter are auto-detected). */
@Component
public class CsvDocumentParser implements DocumentParser {

    @Value("${knowbuddy.ingestion.max-rows-per-sheet:50000}")
    private int maxRows;

    @Override
    public boolean supports(FileType fileType) {
        return fileType == FileType.CSV;
    }

    @Override
    public ParsedDocument parse(InputStream inputStream, String fileName) {
        return parseViaTempFile(inputStream, fileName);
    }

    @Override
    public ParsedDocument parse(Path path, String fileName) {
        try {
            TableData table = CsvTableReader.read(path, fileName, maxRows);
            if (table == null) {
                throw new DocumentProcessingException("'" + fileName + "' has no data rows (only a header, or empty).");
            }
            
            ParsedDocument parsedDocument = new ParsedDocument();
            parsedDocument.setFileName(fileName);
            parsedDocument.setFullText("");
            parsedDocument.setPageTexts(List.of());
            parsedDocument.setTotalPages(1);
            parsedDocument.setTables(List.of(table));
          
            return parsedDocument;
//            return ParsedDocument.builder()
//                    .fileName(fileName)
//                    .fullText("")
//                    .pageTexts(List.of())
//                    .totalPages(1)
//                    .tables(List.of(table))
//                    .build();
        } catch (DocumentProcessingException e) {
            throw e;
        } catch (Exception e) {
            throw new DocumentProcessingException("Could not parse '" + fileName + "' as CSV: " + e.getMessage(), e);
        }
    }
}
