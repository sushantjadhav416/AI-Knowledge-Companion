package com.knowbuddy.document.tabular;

import java.util.List;

/**
 * One table extracted from a CSV file or from one sheet of a workbook.
 *
 * @param name       sheet name (or the file name for CSV)
 * @param headers    column names, already de-duplicated
 * @param rows       the data rows that were kept (capped by max-rows-per-sheet)
 * @param rowNumbers source row number of every kept row (matches the row label in Excel)
 * @param totalRows  data rows seen in the source, including rows beyond the cap
 */
public record TableData(
        String name,
        List<String> headers,
        List<List<String>> rows,
        List<Long> rowNumbers,
        long totalRows) {

    public boolean isTruncated() {
        return totalRows > rows.size();
    }
}
