package com.verlind.devassistant.document;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class ExcelDocumentReader implements DocumentReader {
    @Override
    public List<Chunk> read(Path file) throws IOException {
        try (Workbook book = WorkbookFactory.create(file.toFile(), null, true)) {
            List<Chunk> chunks = new ArrayList<>();
            for (Sheet sheet : book) {
                StringBuilder out = new StringBuilder();
                for (Row row : sheet) {
                    for (Cell cell : row) {
                        String value = value(cell);
                        if (!value.isEmpty()) {
                            out.append(cell.getAddress().formatAsString()).append('=').append(value).append("; ");
                        }
                    }
                    out.append('\n');
                    if (out.length() > 200_000) { out.append("(sheet cut short)"); break; }
                }
                chunks.add(new Chunk("Sheet " + sheet.getSheetName(), out.toString().strip()));
            }
            return chunks;
        }
    }

    /** Reads a range such as A1:D20. Empty cells stay empty between the separators. */
    String range(Path file, String sheetName, String range) throws IOException {
        CellRangeAddress area = CellRangeAddress.valueOf(range);
        if (area.getFirstRow() < 0 || area.getFirstColumn() < 0 || area.getNumberOfCells() > 2000) {
            throw new IllegalArgumentException("Use a range like A1:D20, at most 2000 cells.");
        }
        try (Workbook book = WorkbookFactory.create(file.toFile(), null, true)) {
            Sheet sheet = book.getSheet(sheetName);
            if (sheet == null) throw new IllegalArgumentException("No sheet named " + sheetName);
            StringBuilder out = new StringBuilder(sheetName + "!" + range + "\n");
            for (int r = area.getFirstRow(); r <= area.getLastRow(); r++) {
                Row row = sheet.getRow(r);
                out.append(r + 1).append(": ");
                for (int c = area.getFirstColumn(); c <= area.getLastColumn(); c++) {
                    Cell cell = row == null ? null : row.getCell(c);
                    out.append(cell == null ? "" : value(cell)).append(" | ");
                }
                out.append('\n');
            }
            return out.toString();
        }
    }

    /** Formulas are shown as formula -> cached result. */
    private static String value(Cell cell) {
        boolean formula = cell.getCellType() == CellType.FORMULA;
        CellType type = formula ? cell.getCachedFormulaResultType() : cell.getCellType();
        String result = switch (type) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> String.valueOf(cell.getNumericCellValue());
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case ERROR -> "#ERROR";
            default -> "";
        };
        return formula ? "=" + cell.getCellFormula() + " -> " + result : result;
    }
}
