package com.ap0stole.sheetsmith.services.excel.access;

import com.ap0stole.sheetsmith.services.excel.SheetResolver;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.util.Map;

/**
 * Stops the steps that would write a hidden column's values somewhere the policy does not reach.
 * A formula over a hidden column stays traceable to it; plain copied values do not, and the next
 * question would read them.
 */
public final class CopyGuard {

    private CopyGuard() {
    }

    /** @throws IllegalArgumentException when the step copies values out of a hidden column */
    public static void check(XSSFWorkbook workbook, AccessPolicy policy, String type, Map<String, Object> properties) {
        if (policy.hidden().isEmpty()) {
            return;
        }
        Integer source = switch (type) {
            case "GROUP_BY" -> groupColumn(properties.get("groupBy"), column(properties.get("range")));
            case "TRANSFORM_COLUMN" -> properties.get("targetRange") == null ? null : column(properties.get("range"));
            default -> null;
        };
        if (source == null || source < 0) {
            return;
        }
        Object index = properties.get("sheetIndex");
        Object name = properties.get("sheetName");
        var sheet = SheetResolver.resolve(workbook, name == null ? null : String.valueOf(name),
                index == null ? null : Integer.valueOf(String.valueOf(index)));
        if (HiddenCells.in(workbook, policy).hidesColumn(workbook.getSheetIndex(sheet), source)) {
            throw new IllegalArgumentException("Column " + CellReference.convertNumToColString(source)
                    + " is hidden from the AI, and this step would copy its values to where they are not."
                    + " Write a formula that refers to the column instead, or let the AI see the column first.");
        }
    }

    /** "groupBy" is a letter, or a position counted from the first column of the range. */
    private static Integer groupColumn(Object raw, Integer firstColumn) {
        String text = raw == null ? "" : String.valueOf(raw).strip();
        if (!text.matches("\\d{1,5}")) {
            return column(raw);
        }
        return firstColumn == null ? null : Integer.valueOf(firstColumn + Integer.parseInt(text) - 1);
    }

    /** The column of "C", "C2:C9" or "Sheet!$C$2"; null when the step itself will refuse the value. */
    private static Integer column(Object raw) {
        if (raw == null) {
            return null;
        }
        String text = String.valueOf(raw);
        text = text.substring(text.lastIndexOf('!') + 1).replace("$", "").strip().toUpperCase();
        try {
            return text.matches("[A-Z]{1,3}")
                    ? CellReference.convertColStringToIndex(text)
                    : CellRangeAddress.valueOf(text).getFirstColumn();
        } catch (RuntimeException _) {
            return null;
        }
    }
}
