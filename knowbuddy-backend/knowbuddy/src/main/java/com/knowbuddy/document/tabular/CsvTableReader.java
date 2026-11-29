package com.knowbuddy.document.tabular;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Streams a CSV/TSV file into a TableData: detects encoding and delimiter, strips a BOM,
 * and falls back to treating quotes literally when the file has broken quoting.
 */
public final class CsvTableReader {

    private static final int DELIMITER_SAMPLE_CHARS = 64 * 1024;

    private CsvTableReader() {}

    /** @return the table, or null when the file has no data rows */
    public static TableData read(Path file, String tableName, int maxRows) throws IOException {
        Charset charset = EncodingDetector.detect(file);
        char delimiter = DelimiterDetector.detect(sample(file, charset));
        try {
            return parse(file, charset, delimiter, '"', tableName, maxRows);
        } catch (IllegalStateException | IllegalArgumentException | java.io.UncheckedIOException e) {
            // Broken quoting (stray quote characters): retry reading quotes literally.
            return parse(file, charset, delimiter, null, tableName, maxRows);
        }
    }

    private static TableData parse(Path file, Charset charset, char delimiter, Character quote,
                                   String tableName, int maxRows) throws IOException {
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setQuote(quote)
                .setIgnoreEmptyLines(true)
                .build();
        TableCollector collector = new TableCollector(tableName, maxRows);
        try (BufferedReader reader = open(file, charset); CSVParser csv = format.parse(reader)) {
            for (CSVRecord record : csv) {
                List<String> cells = new ArrayList<>(record.size());
                for (String value : record) cells.add(value == null ? "" : value);
                collector.addRow(record.getRecordNumber(), cells);
            }
        }
        return collector.build();
    }

    private static String sample(Path file, Charset charset) throws IOException {
        try (BufferedReader reader = open(file, charset)) {
            char[] buf = new char[DELIMITER_SAMPLE_CHARS];
            int n = reader.read(buf);
            return n <= 0 ? "" : new String(buf, 0, n);
        }
    }

    /** InputStreamReader (not Files.newBufferedReader) so stray bytes are replaced, not fatal. */
    private static BufferedReader open(Path file, Charset charset) throws IOException {
        Reader in = new InputStreamReader(Files.newInputStream(file), charset);
        BufferedReader reader = new BufferedReader(in);
        reader.mark(1);
        int first = reader.read();
        if (first != 0xFEFF) reader.reset(); // keep everything except a byte-order mark
        return reader;
    }
}
