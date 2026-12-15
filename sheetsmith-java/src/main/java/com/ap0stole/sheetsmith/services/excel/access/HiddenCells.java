package com.ap0stole.sheetsmith.services.excel.access;

import org.apache.poi.ss.util.CellReference;
import com.ap0stole.sheetsmith.services.excel.CellValues;
import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy.HiddenColumn;
import org.apache.poi.ss.formula.FormulaParser;
import org.apache.poi.ss.formula.FormulaType;
import org.apache.poi.ss.formula.ptg.Area3DPxg;
import org.apache.poi.ss.formula.ptg.AreaPtgBase;
import org.apache.poi.ss.formula.ptg.Ptg;
import org.apache.poi.ss.formula.ptg.Pxg3D;
import org.apache.poi.ss.formula.ptg.Ref3DPxg;
import org.apache.poi.ss.formula.ptg.RefPtgBase;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFEvaluationWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Where a policy's hidden columns are in one workbook as it stands now.
 * <p>
 * It fails closed. A title that is no longer on its sheet hides that whole sheet, and a sheet that
 * is no longer there hides the whole workbook: the column was renamed or moved, not made public.
 */
public final class HiddenCells {

    private final XSSFWorkbook workbook;
    private final Set<Integer> closedSheets = new HashSet<>();
    private final Map<Integer, Set<Integer>> columns = new HashMap<>();
    private final Map<Integer, Integer> headerRows = new HashMap<>();
    private final List<HiddenColumn> missing = new ArrayList<>();

    private HiddenCells(XSSFWorkbook workbook) {
        this.workbook = workbook;
    }

    public static HiddenCells in(XSSFWorkbook workbook, AccessPolicy policy) {
        HiddenCells cells = new HiddenCells(workbook);
        if (!policy.hidden().isEmpty()) {
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            policy.hidden().forEach(hidden -> cells.locate(hidden, evaluator));
        }
        return cells;
    }

    private void locate(HiddenColumn hidden, FormulaEvaluator evaluator) {
        int sheetIndex = workbook.getSheetIndex(hidden.sheet());
        if (sheetIndex < 0) {
            missing.add(hidden);
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                closedSheets.add(i);
            }
            return;
        }
        if (hidden.column() == null) {
            closedSheets.add(sheetIndex);
            return;
        }
        Row header = headerRow(workbook.getSheetAt(sheetIndex), evaluator);
        boolean found = false;
        if (header != null && !title(hidden.column()).isEmpty()) {
            for (Cell cell : header) {
                if (sameTitle(title(CellValues.of(cell, evaluator)), hidden.column())) {
                    columns.computeIfAbsent(sheetIndex, i -> new HashSet<>()).add(cell.getColumnIndex());
                    headerRows.put(sheetIndex, header.getRowNum());
                    found = true;
                }
            }
        }
        if (!found && header != null && hidden.column().matches("\\(column [A-Z]{1,3}\\)")) {
            // No title to go by. Only used for what is worked out anew on each revision: a letter
            // that was saved would point at the neighbour after one inserted column.
            String letter = hidden.column().replaceAll("\\(column |\\)", "");
            columns.computeIfAbsent(sheetIndex, i -> new HashSet<>()).add(CellReference.convertColStringToIndex(letter));
            headerRows.put(sheetIndex, header.getRowNum());
            found = true;
        }
        if (!found) {
            missing.add(hidden);
            closedSheets.add(sheetIndex);
        }
    }

    /** The first row that holds anything, which is where a sheet's column titles are read from. */
    public static Row headerRow(Sheet sheet, FormulaEvaluator evaluator) {
        for (Row row : sheet) {
            for (Cell cell : row) {
                if (!title(CellValues.of(cell, evaluator)).isEmpty()) {
                    return row;
                }
            }
        }
        return null;
    }

    public static String title(Object value) {
        return value == null ? "" : String.valueOf(value).strip().replaceAll("\\s+", " ");
    }

    private static boolean sameTitle(String a, String b) {
        return title(a).toLowerCase(Locale.ROOT).equals(title(b).toLowerCase(Locale.ROOT));
    }

    /** Policy entries that no longer match anything, each of which has closed a sheet or more. */
    public List<HiddenColumn> missing() {
        return missing;
    }

    public boolean closed(int sheetIndex) {
        return closedSheets.contains(sheetIndex);
    }

    public boolean hidesColumn(int sheetIndex, int column) {
        return closed(sheetIndex) || columns.getOrDefault(sheetIndex, Set.of()).contains(column);
    }

    /** The title of a hidden column stays readable; on a closed sheet nothing does. */
    boolean hidesCell(int sheetIndex, int row, int column) {
        return closed(sheetIndex)
                || (hidesColumn(sheetIndex, column) && row > headerRows.get(sheetIndex));
    }

    /**
     * Whether a formula reads a hidden cell directly. An unreadable formula counts as one that does.
     * <p>
     * Errors already spread through arithmetic on their own; this is for the functions that skip
     * them, where COUNTIF over a hidden column would answer a confident and wrong 0.
     */
    public boolean readBy(String formula, int sheetIndex) {
        if (closedSheets.isEmpty() && columns.isEmpty()) {
            return false;
        }
        Ptg[] tokens;
        try {
            tokens = FormulaParser.parse(formula, XSSFEvaluationWorkbook.create(workbook),
                    FormulaType.CELL, sheetIndex, 0);
        } catch (RuntimeException _) {
            return true;
        }
        for (Ptg token : tokens) {
            if (token instanceof RefPtgBase ref
                    && reads(token, sheetIndex, ref.getRow(), ref.getColumn(), ref.getColumn())) {
                return true;
            }
            if (token instanceof AreaPtgBase area
                    && reads(token, sheetIndex, area.getLastRow(), area.getFirstColumn(), area.getLastColumn())) {
                return true;
            }
        }
        return false;
    }

    private boolean reads(Ptg token, int ownSheet, int lastRow, int firstColumn, int lastColumn) {
        int first = ownSheet;
        int last = ownSheet;
        if (token instanceof Pxg3D named) {
            if (external(token)) {
                return false;
            }
            first = workbook.getSheetIndex(named.getSheetName());
            last = named.getLastSheetName() == null ? first : workbook.getSheetIndex(named.getLastSheetName());
        }
        for (int sheet = Math.min(first, last); sheet <= Math.max(first, last); sheet++) {
            if (closed(sheet)) {
                return true;
            }
            for (int column : columns.getOrDefault(sheet, Set.of())) {
                if (column >= firstColumn && column <= lastColumn && lastRow > headerRows.get(sheet)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean external(Ptg token) {
        return (token instanceof Ref3DPxg ref && ref.getExternalWorkbookNumber() > 0)
                || (token instanceof Area3DPxg area && area.getExternalWorkbookNumber() > 0);
    }
}
