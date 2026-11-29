package com.knowbuddy.document.tabular;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds a deterministic schema and statistics description of a table (no LLM involved).
 * Row-level retrieval cannot answer "how many rows?" or "what is the average salary?",
 * so these lines become "dataset profile" chunks that can.
 */
public final class TableProfiler {

    private static final int MAX_DISTINCT_TRACKED = 1000;
    private static final int LOW_CARDINALITY = 20;
    private static final int TOP_VALUES = 8;
    private static final int PREVIEW_CHARS = 40;

    private TableProfiler() {}

    /** First line is the table summary, followed by one line per column. */
    public static List<String> profile(TableData table) {
        List<String> lines = new ArrayList<>();
        int cols = table.headers().size();

        StringBuilder summary = new StringBuilder();
        summary.append("This table has ").append(count(table.totalRows()))
                .append(" data rows (records) and ").append(cols).append(" columns.");
        if (!table.rows().isEmpty()) {
            summary.append(" Data is on source rows ").append(table.rowNumbers().get(0))
                    .append(" to ").append(table.rowNumbers().get(table.rowNumbers().size() - 1)).append('.');
        }
        if (table.isTruncated()) {
            summary.append(" Only the first ").append(count(table.rows().size()))
                    .append(" rows were indexed, and the statistics below cover those rows only.");
        }
        lines.add(summary.toString());

        for (int c = 0; c < cols; c++) lines.add(describeColumn(table, c));
        return lines;
    }

    private static String describeColumn(TableData table, int c) {
        String name = table.headers().get(c);
        int nonEmpty = 0;
        int numeric = 0;
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        double sum = 0;
        Map<String, Integer> counts = new LinkedHashMap<>();
        boolean capped = false;

        for (List<String> row : table.rows()) {
            String v = c < row.size() ? row.get(c).trim() : "";
            if (v.isEmpty()) continue;
            nonEmpty++;

            Double d = Numbers.parse(v);
            if (d != null) {
                numeric++;
                min = Math.min(min, d);
                max = Math.max(max, d);
                sum += d;
            }

            Integer current = counts.get(v);
            if (current != null) counts.put(v, current + 1);
            else if (counts.size() < MAX_DISTINCT_TRACKED) counts.put(v, 1);
            else capped = true;
        }

        if (nonEmpty == 0) return "- " + name + ": empty column";

        if (numeric >= 0.9 * nonEmpty) {
            return "- " + name + " (numeric, " + count(numeric) + " values): min " + Numbers.format(min)
                    + ", max " + Numbers.format(max)
                    + ", mean " + Numbers.format(sum / numeric)
                    + ", sum " + Numbers.format(sum);
        }

        StringBuilder sb = new StringBuilder("- ").append(name).append(" (text, ")
                .append(count(nonEmpty)).append(" values, ")
                .append(counts.size()).append(capped ? "+" : "").append(" distinct): ");

        if (!capped && counts.size() <= LOW_CARDINALITY) {
            List<Map.Entry<String, Integer>> sorted = new ArrayList<>(counts.entrySet());
            sorted.sort((a, b) -> b.getValue() - a.getValue());
            sb.append("values ");
            int shown = 0;
            for (Map.Entry<String, Integer> e : sorted) {
                if (shown++ == TOP_VALUES) { sb.append(", ..."); break; }
                if (shown > 1) sb.append(", ");
                sb.append(preview(e.getKey())).append(" (").append(e.getValue()).append(')');
            }
        } else {
            sb.append("examples ");
            int shown = 0;
            for (String k : counts.keySet()) {
                if (shown++ == 3) break;
                if (shown > 1) sb.append(", ");
                sb.append(preview(k));
            }
        }
        return sb.toString();
    }

    private static String preview(String v) {
        String s = v.replace('\n', ' ').replace('\r', ' ');
        return s.length() > PREVIEW_CHARS ? s.substring(0, PREVIEW_CHARS - 3) + "..." : s;
    }

    private static String count(long n) {
        return String.format(Locale.US, "%,d", n);
    }
}
