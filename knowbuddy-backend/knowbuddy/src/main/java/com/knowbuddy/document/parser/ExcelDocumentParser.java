package com.knowbuddy.document.parser;

import com.knowbuddy.common.exception.DocumentProcessingException;
import com.knowbuddy.document.dto.ParsedDocument;
import com.knowbuddy.document.model.FileType;
import com.knowbuddy.document.tabular.TableCollector;
import com.knowbuddy.document.tabular.TableData;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.model.SharedStrings;
import org.apache.poi.xssf.model.StylesTable;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Parses .xlsx/.xlsm (streamed with POI's SAX reader, so a large workbook is never held in
 * memory as a DOM) and legacy .xls. Every sheet with data becomes one table; the first
 * non-empty row of a sheet is treated as the header when it looks like one.
 * Cell values are read as Excel displays them (dates, currency, percentages).
 */
@Component
public class ExcelDocumentParser implements DocumentParser {

    @Value("${knowbuddy.ingestion.max-rows-per-sheet:50000}")
    private int maxRows;

    @Override
    public boolean supports(FileType fileType) {
        return fileType == FileType.XLSX || fileType == FileType.XLS;
    }

    @Override
    public ParsedDocument parse(InputStream inputStream, String fileName) {
        return parseViaTempFile(inputStream, fileName);
    }

    @Override
    public ParsedDocument parse(Path path, String fileName) {
        boolean legacy = FileType.fromFilename(fileName) == FileType.XLS;
        try {
            List<TableData> tables = legacy ? readXls(path) : readXlsx(path);
            if (tables.isEmpty()) {
                throw new DocumentProcessingException("'" + fileName + "' has no sheets with data rows.");
            }
            
            ParsedDocument parsedDocument = new ParsedDocument();
            parsedDocument.setFileName(fileName);
            parsedDocument.setFullText("");
            parsedDocument.setPageTexts(List.of());
            parsedDocument.setTotalPages(tables.size());
            parsedDocument.setTables(tables);
            
            return parsedDocument;
//            return ParsedDocument.builder()
//                    .fileName(fileName)
//                    .fullText("")
//                    .pageTexts(List.of())
//                    .totalPages(tables.size())
//                    .tables(tables)
//                    .build();
        } catch (DocumentProcessingException e) {
            throw e;
        } catch (Exception e) {
            throw new DocumentProcessingException("Could not read '" + fileName
                    + "'. The workbook may be password-protected, corrupted, or not a real "
                    + (legacy ? ".xls" : ".xlsx") + " file.", e);
        }
    }

    // ── .xlsx: SAX streaming ──────────────────────────────────────────────────

    private List<TableData> readXlsx(Path path) throws Exception {
        List<TableData> tables = new ArrayList<>();
        try (OPCPackage pkg = OPCPackage.open(path.toFile(), PackageAccess.READ)) {
            XSSFReader reader = new XSSFReader(pkg);
            SharedStrings strings = reader.getSharedStringsTable();
            StylesTable styles = reader.getStylesTable();
            XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();

            while (sheets.hasNext()) {
                try (InputStream sheetStream = sheets.next()) {
                    TableCollector collector = new TableCollector(sheets.getSheetName(), maxRows);
                    XMLReader xml = XMLHelper.newXMLReader();
                    xml.setContentHandler(new XSSFSheetXMLHandler(
                            styles, strings, new SheetHandler(collector), new DataFormatter(), false));
                    xml.parse(new InputSource(sheetStream));
                    TableData table = collector.build();
                    if (table != null) tables.add(table);
                }
            }
        }
        return tables;
    }

    /** Receives rows from the SAX handler. Empty cells are not reported, so gaps are filled by column index. */
    private static final class SheetHandler implements XSSFSheetXMLHandler.SheetContentsHandler {
        private final TableCollector collector;
        private List<String> current = new ArrayList<>();

        SheetHandler(TableCollector collector) {
            this.collector = collector;
        }

        @Override
        public void startRow(int rowNum) {
            current = new ArrayList<>();
        }

        @Override
        public void endRow(int rowNum) {
            collector.addRow(rowNum + 1L, current); // rowNum is 0-based; Excel shows 1-based
        }

        @Override
        public void cell(String cellReference, String formattedValue, XSSFComment comment) {
            String value = formattedValue == null ? "" : formattedValue.trim();
            if (cellReference == null) {
                current.add(value);
                return;
            }
            int col = new CellReference(cellReference).getCol();
            while (current.size() < col) current.add("");
            if (current.size() == col) current.add(value);
            else current.set(col, value);
        }

        // Declared without @Override: abstract in old POI releases, a default method in 5.x.
        public void headerFooter(String text, boolean isHeader, String tagName) {
            // headers and footers are not data
        }
    }

    // ── .xls: classic model (the format is capped at 65,536 rows per sheet) ───

    private List<TableData> readXls(Path path) throws Exception {
        List<TableData> tables = new ArrayList<>();
        try (Workbook workbook = WorkbookFactory.create(path.toFile(), null, true)) {
            DataFormatter formatter = new DataFormatter();
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();

            for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
                if (workbook.isSheetHidden(s) || workbook.isSheetVeryHidden(s)) continue;
                Sheet sheet = workbook.getSheetAt(s);
                TableCollector collector = new TableCollector(sheet.getSheetName(), maxRows);

                for (Row row : sheet) {
                    int last = row.getLastCellNum();
                    if (last <= 0) continue;
                    List<String> cells = new ArrayList<>(last);
                    for (int c = 0; c < last; c++) {
                        Cell cell = row.getCell(c, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                        cells.add(cell == null ? "" : display(formatter, cell, evaluator));
                    }
                    collector.addRow(row.getRowNum() + 1L, cells);
                }
                TableData table = collector.build();
                if (table != null) tables.add(table);
            }
        }
        return tables;
    }

    private static String display(DataFormatter formatter, Cell cell, FormulaEvaluator evaluator) {
        try {
            return formatter.formatCellValue(cell, evaluator).trim();
        } catch (RuntimeException e) {
            return formatter.formatCellValue(cell).trim(); // unsupported formula: show the cached value
        }
    }
}
