package com.knowbuddy.document.model;

import com.knowbuddy.common.exception.DocumentProcessingException;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;

public enum FileType {
    PDF(false), DOCX(false), TXT(false), MD(false),
    CSV(true), XLSX(true), XLS(true);

    public static final String SUPPORTED_EXTENSIONS = ".pdf, .docx, .txt, .md, .csv, .tsv, .xlsx, .xlsm, .xls";

    private final boolean tabular;

    FileType(boolean tabular) {
        this.tabular = tabular;
    }

    /** True for spreadsheets and delimited files, which are parsed into tables rather than prose. */
    public boolean isTabular() {
        return tabular;
    }

    /**
     * The file extension decides the type. The browser-supplied content type is not reliable:
     * Windows reports .csv files as application/vnd.ms-excel, and .md often has no type at all.
     */
    public static FileType fromFilename(String filename) {
        String name = filename == null ? "" : filename.toLowerCase(Locale.ROOT).trim();
        if (name.endsWith(".pdf")) return PDF;
        if (name.endsWith(".docx")) return DOCX;
        if (name.endsWith(".txt")) return TXT;
        if (name.endsWith(".md")) return MD;
        if (name.endsWith(".csv") || name.endsWith(".tsv")) return CSV;
        if (name.endsWith(".xlsx") || name.endsWith(".xlsm")) return XLSX;
        if (name.endsWith(".xls")) return XLS;
        throw new DocumentProcessingException(
                "Unsupported file type: '" + filename + "'. Supported: " + SUPPORTED_EXTENSIONS);
    }

    public static FileType fromMultipartFile(MultipartFile file) {
        return fromFilename(file.getOriginalFilename());
    }
}
