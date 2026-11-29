package com.knowbuddy.document.tabular;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Collects rows from a streaming reader (CSV records, Excel SAX events) into a TableData.
 * Decides whether the first non-empty row is a header, de-duplicates column names and keeps
 * at most maxRows data rows while still counting the rest.
 */
public final class TableCollector {

    private final String name;
    private final int maxRows;
    private final List<List<String>> rows = new ArrayList<>();
    private final List<Long> rowNumbers = new ArrayList<>();
    private List<String> headers;
    private boolean headerDecided;
    private long totalRows;

    public TableCollector(String name, int maxRows) {
        this.name = name;
        this.maxRows = Math.max(1, maxRows);
    }

    public void addRow(long sourceRowNumber, List<String> cells) {
        int last = cells.size();
        while (last > 0 && isBlank(cells.get(last - 1))) last--;
        if (last == 0) return; // completely empty row

        List<String> row = new ArrayList<>(last);
        for (int i = 0; i < last; i++) {
            String c = cells.get(i);
            row.add(c == null ? "" : c.trim());
        }

        if (!headerDecided) {
            headerDecided = true;
            if (looksLikeHeader(row)) {
                headers = normaliseHeaders(row);
                return;
            }
            headers = new ArrayList<>(); // no header row: columns become "Column N"
        }

        totalRows++;
        if (rows.size() < maxRows) {
            rows.add(row);
            rowNumbers.add(sourceRowNumber);
        }
    }

    /** Returns null when there is nothing to index (no rows, or a header with no data). */
    public TableData build() {
        if (headers == null || rows.isEmpty()) return null;
        int cols = headers.size();
        for (List<String> r : rows) cols = Math.max(cols, r.size());
        List<String> full = new ArrayList<>(headers);
        for (int i = full.size(); i < cols; i++) full.add("Column " + (i + 1));
        return new TableData(name, full, rows, rowNumbers, totalRows);
    }

    private static boolean looksLikeHeader(List<String> row) {
        int nonEmpty = 0;
        int numeric = 0;
        for (String c : row) {
            if (c.isBlank()) continue;
            nonEmpty++;
            if (Numbers.parse(c) != null) numeric++;
        }
        return nonEmpty > 0 && numeric < nonEmpty;
    }

    private static List<String> normaliseHeaders(List<String> row) {
        List<String> out = new ArrayList<>(row.size());
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < row.size(); i++) {
            String h = row.get(i);
            if (h.isBlank()) h = "Column " + (i + 1);
            String candidate = h;
            int n = 2;
            while (!seen.add(candidate.toLowerCase(Locale.ROOT))) {
                candidate = h + "_" + n++;
            }
            out.add(candidate);
        }
        return out;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
