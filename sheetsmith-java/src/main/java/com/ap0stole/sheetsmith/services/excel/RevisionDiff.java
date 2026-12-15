package com.ap0stole.sheetsmith.services.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * What differs between two workbooks, cell by cell, compared by position: a sort or an inserted row
 * shows as many changed cells, which is what happened to the file.
 */
public final class RevisionDiff {

    /** Enough to read; the counts say how much more there is. */
    static final int MAX_LISTED = 200;

    /** @param formatOnly the content is the same and only the look or number format changed */
    public record Change(String sheet, String cell, String before, String after, boolean formatOnly) {}

    public record Result(List<Change> changes, int contentChanged, int formatChanged,
                         List<String> sheetsAdded, List<String> sheetsRemoved) {}

    private RevisionDiff() {
    }

    public static Result between(Workbook before, Workbook after) {
        List<Change> changes = new ArrayList<>();
        int content = 0;
        int format = 0;
        List<String> added = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        for (Sheet old : before) {
            if (after.getSheet(old.getSheetName()) == null) removed.add(old.getSheetName());
        }
        for (Sheet now : after) {
            Sheet old = before.getSheet(now.getSheetName());
            if (old == null) {
                added.add(now.getSheetName());
                continue;
            }
            var rows = new TreeSet<Integer>();
            old.forEach(row -> rows.add(row.getRowNum()));
            now.forEach(row -> rows.add(row.getRowNum()));
            for (int r : rows) {
                Row a = old.getRow(r);
                Row b = now.getRow(r);
                var columns = new TreeSet<Integer>();
                if (a != null) a.forEach(cell -> columns.add(cell.getColumnIndex()));
                if (b != null) b.forEach(cell -> columns.add(cell.getColumnIndex()));
                for (int c : columns) {
                    Cell x = a == null ? null : a.getCell(c);
                    Cell y = b == null ? null : b.getCell(c);
                    String was = content(x);
                    String is = content(y);
                    boolean changed = !was.equals(is);
                    if (!changed && look(x).equals(look(y))) continue;
                    if (changed) content++;
                    else format++;
                    if (changes.size() < MAX_LISTED) {
                        String address = new org.apache.poi.ss.util.CellAddress(r, c).formatAsString();
                        changes.add(new Change(now.getSheetName(), address, was, is, !changed));
                    }
                }
            }
        }
        return new Result(changes, content, format, added, removed);
    }

    /** Text is quoted, so "5" typed as text and the number 5 are told apart. */
    private static String content(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) return "";
        return switch (cell.getCellType()) {
            case STRING -> "\"" + cell.getStringCellValue() + "\"";
            case FORMULA -> "=" + cell.getCellFormula();
            case NUMERIC -> String.valueOf(CellValues.tidy(cell.getNumericCellValue()));
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> "#ERROR";
        };
    }

    /** Style by what it looks like, not by its index, which differs between two files. */
    private static String look(Cell cell) {
        if (cell == null) return plain();
        CellStyle style = cell.getCellStyle();
        var font = cell.getSheet().getWorkbook().getFontAt(style.getFontIndex());
        String colours = style instanceof XSSFCellStyle x && x.getFillForegroundColorColor() != null
                ? x.getFillForegroundColorColor().getARGBHex() : "";
        String look = String.join("|", style.getDataFormatString(), String.valueOf(font.getBold()),
                String.valueOf(font.getItalic()), String.valueOf(style.getFillPattern()), colours,
                String.valueOf(style.getAlignment()), String.valueOf(style.getBorderTop()),
                String.valueOf(style.getBorderBottom()));
        return look;
    }

    private static String plain() {
        return "General|false|false|NO_FILL||GENERAL|NONE|NONE";
    }
}
