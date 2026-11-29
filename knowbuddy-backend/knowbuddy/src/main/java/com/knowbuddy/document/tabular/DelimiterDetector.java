package com.knowbuddy.document.tabular;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Picks the delimiter that splits the first lines into the same number of fields. */
public final class DelimiterDetector {

    private static final char[] CANDIDATES = {',', ';', '\t', '|'};

    private DelimiterDetector() {}

    public static char detect(String sample) {
        List<String> lines = sample.lines().filter(l -> !l.isBlank()).limit(30).toList();
        if (lines.isEmpty()) return ',';

        char best = ',';
        long bestScore = 0;
        for (char d : CANDIDATES) {
            Map<Integer, Integer> frequency = new HashMap<>();
            for (String line : lines) frequency.merge(countOutsideQuotes(line, d), 1, Integer::sum);

            int modal = 0;
            int modalFrequency = 0;
            for (Map.Entry<Integer, Integer> e : frequency.entrySet()) {
                if (e.getKey() == 0) continue;
                if (e.getValue() > modalFrequency || (e.getValue() == modalFrequency && e.getKey() > modal)) {
                    modal = e.getKey();
                    modalFrequency = e.getValue();
                }
            }
            long score = (long) modalFrequency * 1000 + modal;
            if (score > bestScore) {
                bestScore = score;
                best = d;
            }
        }
        return best;
    }

    private static int countOutsideQuotes(String line, char delimiter) {
        int count = 0;
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') inQuotes = !inQuotes;
            else if (ch == delimiter && !inQuotes) count++;
        }
        return count;
    }
}
