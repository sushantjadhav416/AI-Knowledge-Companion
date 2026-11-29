package com.knowbuddy.document.tabular;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns a table into chunks for embedding. Plain character splitting would cut rows in half and
 * separate values from their column names, so instead:
 *  - profile chunks describe the schema and column statistics (answers whole-table questions)
 *  - row chunks hold whole rows rendered as "Column=value" pairs, each chunk repeating the
 *    source and column list so it makes sense on its own
 */
public final class TabularChunker {

    public enum Kind { PROFILE, ROWS }

    /** rowStart/rowEnd are source row numbers (0 for profile chunks). */
    public record TableChunk(String text, String sheetName, long rowStart, long rowEnd, Kind kind) {}

    private static final int MAX_CELL_CHARS = 400;
    private static final int MAX_ROW_CHARS = 6000;
    private static final int MAX_COLUMN_LIST_CHARS = 400;

    private final int targetChars;

    public TabularChunker(int targetChars) {
        this.targetChars = Math.max(300, targetChars);
    }

    public List<TableChunk> chunk(String documentName, TableData table) {
        String header = header(documentName, table);
        List<TableChunk> out = new ArrayList<>();
        profileChunks(header, table, out);
        rowChunks(header, table, out);
        return out;
    }

    private void profileChunks(String header, TableData table, List<TableChunk> out) {
        String label = "Dataset profile (schema and column statistics):\n";
        StringBuilder body = new StringBuilder();
        for (String line : TableProfiler.profile(table)) {
            if (body.length() > 0
                    && header.length() + label.length() + body.length() + line.length() + 1 > targetChars) {
                out.add(new TableChunk(header + label + body, table.name(), 0, 0, Kind.PROFILE));
                body.setLength(0);
            }
            body.append(line).append('\n');
        }
        if (body.length() > 0) {
            out.add(new TableChunk(header + label + body, table.name(), 0, 0, Kind.PROFILE));
        }
    }

    private void rowChunks(String header, TableData table, List<TableChunk> out) {
        StringBuilder body = new StringBuilder();
        long start = 0;
        long end = 0;
        for (int i = 0; i < table.rows().size(); i++) {
            String line = renderRow(table, i);
            if (body.length() > 0 && header.length() + body.length() + line.length() > targetChars) {
                out.add(new TableChunk(header + body, table.name(), start, end, Kind.ROWS));
                body.setLength(0);
            }
            long rowNumber = table.rowNumbers().get(i);
            if (body.length() == 0) start = rowNumber;
            end = rowNumber;
            body.append(line);
        }
        if (body.length() > 0) {
            out.add(new TableChunk(header + body, table.name(), start, end, Kind.ROWS));
        }
    }

    private String header(String documentName, TableData table) {
        String source = table.name().equals(documentName)
                ? documentName
                : documentName + " — sheet \"" + table.name() + "\"";
        String cols = String.join(" | ", table.headers());
        if (cols.length() > MAX_COLUMN_LIST_CHARS) cols = cols.substring(0, MAX_COLUMN_LIST_CHARS - 3) + "...";
        return "Source: " + source + "\nColumns: " + cols + "\n";
    }

    private String renderRow(TableData table, int index) {
        List<String> row = table.rows().get(index);
        List<String> headers = table.headers();
        StringBuilder sb = new StringBuilder("Row ").append(table.rowNumbers().get(index)).append(": ");
        boolean first = true;
        for (int c = 0; c < row.size(); c++) {
            String v = row.get(c).trim();
            if (v.isEmpty()) continue;
            v = v.replace('\n', ' ').replace('\r', ' ');
            if (v.length() > MAX_CELL_CHARS) v = v.substring(0, MAX_CELL_CHARS - 3) + "...";
            if (!first) sb.append("; ");
            sb.append(c < headers.size() ? headers.get(c) : "Column " + (c + 1)).append('=').append(v);
            first = false;
        }
        if (sb.length() > MAX_ROW_CHARS) {
            sb.setLength(MAX_ROW_CHARS - 3);
            sb.append("...");
        }
        return sb.append('\n').toString();
    }
}
