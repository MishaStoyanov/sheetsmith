package com.ap0stole.sheetsmith.services.excel.query;

import com.ap0stole.sheetsmith.services.excel.transform.ToNumberTransform;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Checks two tables against each other: a statement and the books, orders and payments. Rows are
 * matched by one or more key columns, and rows that share a key are added up first, so an order paid
 * in two parts agrees with its two payments. Plain rules; no model is involved.
 */
public final class Reconciler {

    public enum Status { DIFFERENT, ONLY_LEFT, ONLY_RIGHT, MATCHED }

    /** @param keys column letters, in the same order on both sides; @param amount a letter or null */
    public record Side(String sheet, List<String> keys, String amount) {
    }

    /**
     * @param tolerance  how far two sums may be apart and still agree
     * @param ignoreSign compares sizes only: money out is negative on a statement and not on a bill
     */
    public record Options(BigDecimal tolerance, boolean ignoreSign) {
    }

    /**
     * One key and what each side has under it.
     *
     * @param leftRows   Excel row numbers, empty when the key is not there
     * @param unreadable an amount was blank or not a number, so the sums cannot be trusted
     */
    public record Entry(Status status, String key, List<Integer> leftRows, List<Integer> rightRows,
                        BigDecimal leftAmount, BigDecimal rightAmount, BigDecimal difference, boolean unreadable) {
    }

    /** @param leftWithoutKey rows whose key is empty; they are compared with nothing */
    public record Result(List<Entry> entries, Map<Status, Integer> counts, BigDecimal leftTotal, BigDecimal rightTotal,
                         int leftWithoutKey, int rightWithoutKey) {
    }

    public record Column(String letter, String name) {
    }

    public record Sheet(String name, List<Column> columns) {
    }

    /** What the two files hold and the choice that fits their values best; sides are null when none does. */
    public record Suggestion(List<Sheet> leftSheets, List<Sheet> rightSheets, Side left, Side right) {
    }

    private static final int SAMPLE = 2000;
    private static final int MAX_AMOUNT_COLUMNS = 12;
    private static final double WORTH_SUGGESTING = 0.2;
    private static final Pattern AMOUNT_NAME = Pattern.compile(
            "(?iu).*(amount|total|sum|price|paid|payment|balance|debit|credit|cost|сум|цін|цен|оплат).*");
    private static final ToNumberTransform TO_NUMBER = new ToNumberTransform();

    private Reconciler() {
    }

    // ── Comparing ─────────────────────────────────────────────────────────────

    public static Result compare(XSSFWorkbook left, XSSFWorkbook right, Side leftSide, Side rightSide, Options options) {
        if (leftSide.keys().isEmpty() || leftSide.keys().size() != rightSide.keys().size()) {
            throw new IllegalArgumentException("Choose at least one column to match by, on both sides.");
        }
        if ((leftSide.amount() == null) != (rightSide.amount() == null)) {
            throw new IllegalArgumentException("Choose the amount on both sides, or on neither.");
        }
        Grouped a = group(table(left, leftSide), leftSide, options);
        Grouped b = group(table(right, rightSide), rightSide, options);
        boolean amounts = leftSide.amount() != null;

        List<Entry> entries = new ArrayList<>();
        a.groups.forEach((key, group) -> entries.add(entry(group, b.groups.get(key), amounts, options)));
        b.groups.forEach((key, group) -> {
            if (!a.groups.containsKey(key)) {
                entries.add(entry(null, group, amounts, options));
            }
        });
        Map<Status, Integer> counts = new LinkedHashMap<>();
        for (Status status : Status.values()) {
            counts.put(status, (int) entries.stream().filter(e -> e.status() == status).count());
        }
        return new Result(entries, counts, amounts ? a.total() : null, amounts ? b.total() : null,
                a.withoutKey, b.withoutKey);
    }

    private static Entry entry(Group left, Group right, boolean amounts, Options options) {
        Group any = left == null ? right : left;
        boolean unreadable = (left != null && left.unreadable) || (right != null && right.unreadable);
        BigDecimal difference = amounts && left != null && right != null ? left.sum.subtract(right.sum) : null;
        Status status;
        if (right == null) {
            status = Status.ONLY_LEFT;
        } else if (left == null) {
            status = Status.ONLY_RIGHT;
        } else if (amounts && (unreadable || difference.abs().compareTo(options.tolerance()) > 0)) {
            status = Status.DIFFERENT;
        } else {
            status = Status.MATCHED;
        }
        return new Entry(status, any.label, left == null ? List.of() : left.rows, right == null ? List.of() : right.rows,
                amounts && left != null ? left.sum : null, amounts && right != null ? right.sum : null,
                difference, amounts && unreadable);
    }

    private static final class Group {
        private final String label;
        private final List<Integer> rows = new ArrayList<>();
        private BigDecimal sum = BigDecimal.ZERO;
        private boolean unreadable;

        private Group(String label) {
            this.label = label;
        }
    }

    private static final class Grouped {
        private final Map<String, Group> groups = new LinkedHashMap<>();
        private int withoutKey;

        private BigDecimal total() {
            return groups.values().stream().map(g -> g.sum).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    private static Grouped group(SheetTables.Table table, Side side, Options options) {
        int[] keys = side.keys().stream().mapToInt(letter -> index(table, letter)).toArray();
        int amount = side.amount() == null ? -1 : index(table, side.amount());
        Grouped grouped = new Grouped();
        for (int r = 0; r < table.rows().size(); r++) {
            Object[] row = table.rows().get(r);
            String key = key(row, keys);
            if (key == null) {
                grouped.withoutKey++;
                continue;
            }
            Group group = grouped.groups.computeIfAbsent(key, k -> new Group(label(row, keys)));
            group.rows.add(table.rowNumbers().get(r));
            if (amount >= 0) {
                BigDecimal value = amount(row[amount]);
                if (value == null) {
                    group.unreadable = true;
                } else {
                    group.sum = group.sum.add(options.ignoreSign() ? value.abs() : value);
                }
            }
        }
        return grouped;
    }

    /** Null when any part of the key is empty: half a key would match things that are not the same. */
    private static String key(Object[] row, int[] columns) {
        StringBuilder key = new StringBuilder();
        for (int column : columns) {
            String part = normal(row[column]);
            if (part == null) {
                return null;
            }
            key.append(part).append('\u0001');
        }
        return key.toString();
    }

    private static String label(Object[] row, int[] columns) {
        List<String> parts = new ArrayList<>();
        for (int column : columns) {
            parts.add(shown(row[column]));
        }
        return String.join(" · ", parts);
    }

    private static String shown(Object value) {
        return String.valueOf(value).strip().replaceAll("T00:00(:00)?$", "");
    }

    /**
     * The same identifier is written differently in two systems: 00123 and 123, "INV 7" and "inv-7".
     * Case, spaces, dashes and leading zeros are not what tells two records apart.
     */
    static String normal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return plain(value);
        }
        String text = shown(value).toLowerCase(Locale.ROOT).replaceAll("[\\s\\u00a0_–—-]+", "");
        if (text.isEmpty()) {
            return null;
        }
        return text.matches("\\d+") ? text.replaceFirst("^0+(?=\\d)", "") : text;
    }

    private static String plain(Object number) {
        return new BigDecimal(number.toString()).stripTrailingZeros().toPlainString();
    }

    private static BigDecimal amount(Object value) {
        if (value instanceof Number) {
            return new BigDecimal(value.toString()).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
        }
        return value instanceof String text
                ? TO_NUMBER.apply(text, Map.of()).map(BigDecimal::new).orElse(null) : null;
    }

    private static SheetTables.Table table(XSSFWorkbook workbook, Side side) {
        return SheetTables.read(workbook).stream().filter(t -> t.name().equals(side.sheet())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No data on sheet \"" + side.sheet() + "\"."));
    }

    private static int index(SheetTables.Table table, String letter) {
        for (int c = 0; c < table.columns().size(); c++) {
            if (table.columns().get(c).letter().equals(letter)) {
                return c;
            }
        }
        throw new IllegalArgumentException("There is no column " + letter + " on sheet \"" + table.name() + "\".");
    }

    // ── Suggesting ────────────────────────────────────────────────────────────

    /** Goes by the values the columns share; the titles only settle a near tie. */
    public static Suggestion suggest(XSSFWorkbook left, XSSFWorkbook right) {
        List<SheetTables.Table> lefts = SheetTables.read(left);
        List<SheetTables.Table> rights = SheetTables.read(right);
        double best = WORTH_SUGGESTING;
        SheetTables.Table bestLeft = null;
        SheetTables.Table bestRight = null;
        int leftKey = -1;
        int rightKey = -1;
        List<List<Keys>> rightKeys = rights.stream().map(Reconciler::keysOf).toList();
        for (SheetTables.Table a : lefts) {
            List<Keys> candidates = keysOf(a);
            for (int s = 0; s < rights.size(); s++) {
                for (Keys x : candidates) {
                    for (Keys y : rightKeys.get(s)) {
                        double score = score(x, y);
                        if (score > best) {
                            best = score;
                            bestLeft = a;
                            bestRight = rights.get(s);
                            leftKey = x.index;
                            rightKey = y.index;
                        }
                    }
                }
            }
        }
        if (bestLeft == null) {
            return new Suggestion(sheets(lefts), sheets(rights), null, null);
        }
        String[] amounts = suggestAmount(bestLeft, leftKey, bestRight, rightKey);
        return new Suggestion(sheets(lefts), sheets(rights),
                new Side(bestLeft.name(), List.of(letter(bestLeft, leftKey)), amounts[0]),
                new Side(bestRight.name(), List.of(letter(bestRight, rightKey)), amounts[1]));
    }

    private record Keys(int index, String title, Set<String> values, double unique) {
    }

    private static List<Keys> keysOf(SheetTables.Table table) {
        List<Keys> keys = new ArrayList<>();
        for (int c = 0; c < table.columns().size(); c++) {
            SheetTables.Column column = table.columns().get(c);
            if (column.type() == SheetTables.Type.DOUBLE || column.type() == SheetTables.Type.BOOLEAN) {
                continue;
            }
            Set<String> values = new HashSet<>();
            int filled = 0;
            for (Object[] row : table.rows()) {
                String value = normal(row[c]);
                if (value != null) {
                    filled++;
                    values.add(value);
                }
            }
            if (filled > 0) {
                // A column of sums can overlap with the other side's as well as an identifier does.
                double weight = AMOUNT_NAME.matcher(column.name()).matches() ? 0.5 : 1;
                keys.add(new Keys(c, column.name(), values, weight * values.size() / filled));
            }
        }
        return keys;
    }

    private static double score(Keys left, Keys right) {
        Set<String> small = left.values.size() <= right.values.size() ? left.values : right.values;
        Set<String> large = small == left.values ? right.values : left.values;
        int sample = Math.min(SAMPLE, small.size());
        long shared = small.stream().limit(SAMPLE).filter(large::contains).count();
        if (shared == 0) {
            return 0;
        }
        return (double) shared / sample * Math.min(left.unique, right.unique)
                + (left.title.equalsIgnoreCase(right.title) ? 0.15 : 0);
    }

    private static String[] suggestAmount(SheetTables.Table left, int leftKey, SheetTables.Table right, int rightKey) {
        double best = WORTH_SUGGESTING;
        String[] found = {null, null};
        List<String> rightAmounts = amountColumns(right, rightKey);
        Options sizes = new Options(BigDecimal.ZERO, true);
        Map<String, Grouped> rightGroups = new LinkedHashMap<>();
        for (String b : rightAmounts) {
            rightGroups.put(b, group(right, new Side(right.name(), List.of(letter(right, rightKey)), b), sizes));
        }
        for (String a : amountColumns(left, leftKey)) {
            Grouped leftGroups = group(left, new Side(left.name(), List.of(letter(left, leftKey)), a), sizes);
            for (String b : rightAmounts) {
                double score = agreement(leftGroups, rightGroups.get(b))
                        + (named(left, a) && named(right, b) ? 0.25 : 0);
                if (score > best) {
                    best = score;
                    found = new String[]{a, b};
                }
            }
        }
        return found;
    }

    private static double agreement(Grouped left, Grouped right) {
        int shared = 0;
        int equal = 0;
        for (Map.Entry<String, Group> entry : left.groups.entrySet()) {
            Group other = right.groups.get(entry.getKey());
            if (other != null) {
                shared++;
                equal += entry.getValue().sum.signum() != 0 && entry.getValue().sum.compareTo(other.sum) == 0 ? 1 : 0;
            }
        }
        return shared == 0 ? 0 : (double) equal / shared;
    }

    private static List<String> amountColumns(SheetTables.Table table, int key) {
        List<String> letters = new ArrayList<>();
        for (int c = 0; c < table.columns().size() && letters.size() < MAX_AMOUNT_COLUMNS; c++) {
            SheetTables.Column column = table.columns().get(c);
            boolean number = column.type() == SheetTables.Type.BIGINT || column.type() == SheetTables.Type.DOUBLE;
            if (c != key && (number || column.textThatIsNumber() > 0 || AMOUNT_NAME.matcher(column.name()).matches())) {
                letters.add(column.letter());
            }
        }
        return letters;
    }

    private static boolean named(SheetTables.Table table, String letter) {
        return AMOUNT_NAME.matcher(table.columns().get(index(table, letter)).name()).matches();
    }

    private static String letter(SheetTables.Table table, int index) {
        return table.columns().get(index).letter();
    }

    private static List<Sheet> sheets(List<SheetTables.Table> tables) {
        return tables.stream().map(t -> new Sheet(t.name(),
                t.columns().stream().map(c -> new Column(c.letter(), c.name())).toList())).toList();
    }
}
