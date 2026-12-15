package com.ap0stole.sheetsmith.services.excel.query;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The sheets of an open workbook as tables, read once per turn. Reading the cells is the slow part
 * of a query, about a second for 20 000 rows, and a turn often asks several. An entry goes with its
 * workbook, or earlier when a step changes it.
 */
public final class TurnTables {

    private static final Map<XSSFWorkbook, List<SheetTables.Table>> READ =
            Collections.synchronizedMap(new WeakHashMap<>());

    private TurnTables() {
    }

    static List<SheetTables.Table> of(XSSFWorkbook workbook) {
        List<SheetTables.Table> tables = READ.get(workbook);
        if (tables == null) {
            tables = SheetTables.read(workbook);
            READ.put(workbook, tables);
        }
        return tables;
    }

    /** Must be called after anything that may have changed the workbook. */
    public static void changed(XSSFWorkbook workbook) {
        READ.remove(workbook);
    }
}
