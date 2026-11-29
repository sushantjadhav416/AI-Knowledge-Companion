package com.knowbuddy.document.tabular;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/** Number parsing and formatting shared by header detection and the profiler. */
final class Numbers {

    private static final Pattern PLAIN = Pattern.compile("[-+]?(\\d+\\.?\\d*|\\.\\d+)([eE][-+]?\\d+)?");
    private static final Pattern GROUPED = Pattern.compile("[-+]?\\d{1,3}(,\\d{3})+(\\.\\d+)?");

    private Numbers() {}

    /** Numeric value of a cell, or null when the cell is not a number. */
    static Double parse(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;

        boolean negativeParens = s.length() > 2 && s.startsWith("(") && s.endsWith(")");
        if (negativeParens) s = s.substring(1, s.length() - 1).trim();

        if (!s.isEmpty() && "$€£₹".indexOf(s.charAt(0)) >= 0) s = s.substring(1).trim();
        if (s.isEmpty()) return null;

        if (GROUPED.matcher(s).matches()) s = s.replace(",", "");
        if (!PLAIN.matcher(s).matches()) return null;

        // Leading zeros mean an identifier (zip code, SKU), not a quantity.
        String digits = (s.startsWith("-") || s.startsWith("+")) ? s.substring(1) : s;
        if (digits.length() > 1 && digits.charAt(0) == '0' && Character.isDigit(digits.charAt(1))) return null;

        try {
            double v = Double.parseDouble(s);
            if (Double.isNaN(v) || Double.isInfinite(v)) return null;
            return negativeParens ? -v : v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String format(double v) {
        if (v == 0) return "0";
        if (Math.abs(v) < 1e15 && Math.abs(v - Math.rint(v)) < 1e-9) {
            return Long.toString((long) Math.rint(v));
        }
        BigDecimal d = BigDecimal.valueOf(v);
        d = Math.abs(v) >= 1
                ? d.setScale(2, RoundingMode.HALF_UP)
                : d.round(new MathContext(4));
        return d.stripTrailingZeros().toPlainString();
    }
}
