package com.knowbuddy.document.parser;

import com.knowbuddy.common.exception.DocumentProcessingException;
import com.knowbuddy.document.dto.ParsedDocument;
import com.knowbuddy.document.model.FileType;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Strategy interface: one implementation per family of file formats. */
public interface DocumentParser {

    boolean supports(FileType fileType);

    ParsedDocument parse(InputStream inputStream, String fileName);

    /** Parsers that need random access or streaming from disk (Excel, CSV) override this. */
    default ParsedDocument parse(Path path, String fileName) {
        try (InputStream in = Files.newInputStream(path)) {
            return parse(in, fileName);
        } catch (IOException e) {
        	System.out.println("Error: "+ e);
            throw new DocumentProcessingException("Could not read file: " + fileName, e);
        }
    }

    /** Helper for path-based parsers that must still satisfy the stream method. */
    default ParsedDocument parseViaTempFile(InputStream in, String fileName) {
        Path tmp = null;
        try {
            tmp = Files.createTempFile("kb-parse-", ".tmp");
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            return parse(tmp, fileName);
        } catch (IOException e) {
        	System.out.println("Error: "+ e);
            throw new DocumentProcessingException("Could not read file: " + fileName, e);
        } finally {
            if (tmp != null) {
                try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
            }
        }
    }
}
