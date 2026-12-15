package com.ap0stole.sheetsmith.services.excel.query;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What looks wrong in a workbook before anybody has asked for anything. Plain rules over the cells:
 * no model is called and nothing leaves the server, so it works with the chat switched off too.
 */
@Component
public class HealthCheck {

    /**
     * @param instruction what to ask the improve flow for; null when there is nothing safe to do
     *                    without the user deciding what is right
     */
    public record Finding(String sheet, String column, String problem, int count, String instruction) {}

    /** Columns whose digits are a label, not a quantity: converting them would lose zeros or meaning. */
    private static final Pattern IDENTIFIER =
            Pattern.compile("(?iu).*(phone|mobile|телефон|моб|tel|zip|postal|code|\\bid\\b|account|iban|card).*");
    private static final Pattern DATE_TEXT =
            Pattern.compile("\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[./]\\d{1,2}[./]\\d{2,4}");

    public List<Finding> check(XSSFWorkbook workbook) {
        List<Finding> findings = new ArrayList<>();
        for (SheetTables.Table table : SheetTables.read(workbook)) {
            for (int c = 0; c < table.columns().size(); c++) {
                column(table, c, findings);
            }
            duplicates(table, findings);
        }
        return findings;
    }

    private void column(SheetTables.Table table, int index, List<Finding> findings) {
        SheetTables.Column column = table.columns().get(index);
        int spaces = 0;
        int dates = 0;
        int errors = 0;
        int filled = 0;
        Set<String> shapes = new HashSet<>();
        Map<String, Set<String>> spellings = new HashMap<>();
        for (Object[] row : table.rows()) {
            if (!(row[index] instanceof String text)) {
                filled += row[index] == null ? 0 : 1;
                continue;
            }
            filled++;
            if (!text.equals(text.strip()) || text.strip().contains("  ")) spaces++;
            if (DATE_TEXT.matcher(text.strip()).matches()) dates++;
            if (text.startsWith("#") && (text.endsWith("!") || text.endsWith("?") || text.equals("#N/A"))) errors++;
            shapes.add(text.strip().replaceAll("\\d", "9"));
            spellings.computeIfAbsent(text.strip().toLowerCase(Locale.ROOT), k -> new HashSet<>()).add(text.strip());
        }

        String name = "\"" + column.name() + "\" (column " + column.letter() + ")";
        boolean identifier = IDENTIFIER.matcher(column.name()).matches();
        if (column.textThatIsNumber() > 0 && !identifier) {
            add(findings, table, column, "Numbers stored as text", column.textThatIsNumber(),
                    "Convert " + name + " to real numbers");
        }
        if (spaces > 0) {
            add(findings, table, column, "Extra spaces", spaces, "Trim extra spaces in " + name);
        }
        // Only a column that repeats itself is a set of categories; names that differ in case are not.
        int mixed = (int) spellings.values().stream().filter(variants -> variants.size() > 1).count();
        if (mixed > 0) {
            add(findings, table, column, "The same value written in different cases", mixed,
                    "Use one letter case for every value in " + name);
        }
        if (dates > 0) {
            add(findings, table, column, "Dates stored as text", dates, "Convert " + name + " to real dates");
        }
        if (column.name().toLowerCase(Locale.ROOT).contains("phone") && shapes.size() > 1) {
            add(findings, table, column, "Phone numbers in different formats", shapes.size(),
                    "Format the phone numbers in " + name + " the same way");
        }
        if (errors > 0) {
            add(findings, table, column, "Formula errors", errors, null);
        }
        int blanks = table.rows().size() - filled;
        if (blanks > 0 && blanks * 5 <= table.rows().size()) {
            add(findings, table, column, "Empty cells in a column that is otherwise filled", blanks, null);
        }
    }

    private void duplicates(SheetTables.Table table, List<Finding> findings) {
        Set<List<Object>> seen = new HashSet<>();
        int repeated = 0;
        for (Object[] row : table.rows()) {
            if (!seen.add(Arrays.asList(row))) repeated++;
        }
        if (repeated > 0) {
            findings.add(new Finding(table.name(), null, "Duplicate rows", repeated,
                    "Remove duplicate rows on sheet \"" + table.name() + "\""));
        }
    }

    private static void add(List<Finding> findings, SheetTables.Table table, SheetTables.Column column,
                            String problem, int count, String instruction) {
        findings.add(new Finding(table.name(), column.letter(), problem, count, instruction));
    }
}
