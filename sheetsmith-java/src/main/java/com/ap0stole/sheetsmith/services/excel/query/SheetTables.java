package com.ap0stole.sheetsmith.services.excel.query;

import com.ap0stole.sheetsmith.services.excel.access.HiddenCells;
import com.ap0stole.sheetsmith.services.excel.access.ModelCopy;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads each sheet as one table: the first row that holds anything is the header, every later
 * non-blank row is a record. A column gets a type only when all of its values agree, so a column of
 * numbers stored as text stays text and the schema says how many of them would convert.
 */
final class SheetTables {

    /** The column holding the 1-based Excel row, so an answer can point at cells. */
    static final String ROW = "_row";

    private static final Pattern DATE_TIME = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?");
    private static final int SAMPLES = 3;

    enum Type { BIGINT, DOUBLE, BOOLEAN, TIMESTAMP, VARCHAR }

    record Column(String name, String letter, Type type, int blanks, int textThatIsNumber,
                  List<Object> samples) {

        Column withoutSamples() {
            return new Column(name, letter, type, blanks, textThatIsNumber, List.of());
        }
    }

    /** @param hidden titles of the columns left out because the model may not read them */
    record Table(String name, List<Column> columns, List<Integer> rowNumbers, List<Object[]> rows,
                 List<String> hidden) {}

    private SheetTables() {
    }

    static List<Table> read(XSSFWorkbook workbook) {
        FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
        List<Table> tables = new ArrayList<>();
        HiddenCells hidden = workbook instanceof ModelCopy copy ? copy.hiddenCells() : null;
        for (Sheet sheet : workbook) {
            if (hidden != null && hidden.closed(workbook.getSheetIndex(sheet))) {
                continue;
            }
            Table table = table(sheet, evaluator);
            if (table != null) {
                tables.add(table);
            }
        }
        return tables;
    }

    private static Table table(Sheet sheet, FormulaEvaluator evaluator) {
        Row header = null;
        int width = 0;
        for (Row row : sheet) {
            if (header == null && !isBlank(row, evaluator)) {
                header = row;
            }
            if (header != null) {
                width = Math.max(width, row.getLastCellNum());
            }
        }
        if (header == null) {
            return null;
        }

        List<Integer> rowNumbers = new ArrayList<>();
        List<Object[]> rows = new ArrayList<>();
        // Only the cells that exist: one stray cell in the last row of a sheet would otherwise cost
        // seventeen billion reads.
        for (Row row : sheet) {
            int r = row.getRowNum();
            if (r <= header.getRowNum()) {
                continue;
            }
            Object[] values = new Object[width];
            boolean any = false;
            for (var cell : row) {
                int c = cell.getColumnIndex();
                Object value = QuerySupport.cellValue(sheet, r, c, evaluator);
                if (value instanceof String text && text.isBlank()) {
                    value = null;
                }
                values[c] = value;
                any |= value != null;
            }
            if (any) {
                rowNumbers.add(r + 1);
                rows.add(values);
            }
        }

        Set<String> taken = new HashSet<>(Set.of(ROW));
        List<Column> columns = new ArrayList<>();
        for (int c = 0; c < width; c++) {
            String letter = CellReference.convertNumToColString(c);
            Object title = QuerySupport.cellValue(sheet, header.getRowNum(), c, evaluator);
            columns.add(column(uniqueName(title, letter, taken), letter, c, rows));
        }
        Table table = new Table(sheet.getSheetName(), columns, rowNumbers, rows, List.of());
        return sheet.getWorkbook() instanceof ModelCopy ? withoutHidden(table) : table;
    }

    /** A column with nothing readable in it is left out, so that a query naming it fails instead of lying. */
    private static Table withoutHidden(Table table) {
        List<Integer> kept = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        for (int c = 0; c < table.columns().size(); c++) {
            int column = c;
            List<Object> values = table.rows().stream().map(row -> row[column]).filter(Objects::nonNull).toList();
            if (!values.isEmpty() && values.stream().allMatch(ModelCopy.WITHHELD::equals)) {
                hidden.add(table.columns().get(c).name());
            } else {
                kept.add(c);
            }
        }
        if (hidden.isEmpty()) {
            return table;
        }
        return new Table(table.name(), kept.stream().map(table.columns()::get).toList(), table.rowNumbers(),
                table.rows().stream().map(row -> kept.stream().map(c -> row[c]).toArray()).toList(), hidden);
    }

    private static boolean isBlank(Row row, FormulaEvaluator evaluator) {
        for (var cell : row) {
            if (!QuerySupport.isBlank(QuerySupport.cellValue(cell, evaluator))) {
                return false;
            }
        }
        return true;
    }

    /** DuckDB compares names without case, so "Name" and "name" have to be told apart here. */
    private static String uniqueName(Object title, String letter, Set<String> taken) {
        String base = title == null || String.valueOf(title).isBlank()
                ? "column_" + letter
                : String.valueOf(title).strip().replaceAll("\\s+", " ");
        String name = base;
        for (int n = 2; !taken.add(name.toLowerCase(Locale.ROOT)); n++) {
            name = base + "_" + n;
        }
        return name;
    }

    private static Column column(String name, String letter, int index, List<Object[]> rows) {
        Type type = null;
        int blanks = 0;
        int textThatIsNumber = 0;
        List<Object> samples = new ArrayList<>();
        for (Object[] row : rows) {
            Object value = row[index];
            if (value == null) {
                blanks++;
                continue;
            }
            if (value instanceof String && QuerySupport.asNumber(value) != null) {
                textThatIsNumber++;
            }
            if (samples.size() < SAMPLES && !samples.contains(value)) {
                samples.add(value);
            }
            type = merge(type, typeOf(value));
        }
        return new Column(name, letter, type == null ? Type.VARCHAR : type, blanks, textThatIsNumber, samples);
    }

    private static Type typeOf(Object value) {
        if (value instanceof Long) return Type.BIGINT;
        if (value instanceof Number) return Type.DOUBLE;
        if (value instanceof Boolean) return Type.BOOLEAN;
        String text = String.valueOf(value);
        if (DATE_TIME.matcher(text).matches()) {
            try {
                LocalDateTime.parse(text);
                return Type.TIMESTAMP;
            } catch (RuntimeException _) {
                return Type.VARCHAR;
            }
        }
        return Type.VARCHAR;
    }

    private static Type merge(Type soFar, Type next) {
        if (soFar == null || soFar == next) return next;
        boolean numbers = (soFar == Type.BIGINT || soFar == Type.DOUBLE) && (next == Type.BIGINT || next == Type.DOUBLE);
        return numbers ? Type.DOUBLE : Type.VARCHAR;
    }
}
