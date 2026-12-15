package com.ap0stole.sheetsmith.services.excel.query;

import com.ap0stole.sheetsmith.services.excel.ReconcileReport;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler.Entry;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler.Options;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler.Result;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler.Side;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler.Status;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReconcilerTest {

    private static final Options EXACT = new Options(BigDecimal.ZERO, false);

    /** Orders beside the payments for them: one paid in two parts, one short, one missing, one extra. */
    private final XSSFWorkbook orders = book("Orders", new Object[][]{
            {"Order ID", "Customer", "Qty", "Total"},
            {"00101", "acme", 2, 100.10}, {"00102", "beta", 1, "1 250,50"},
            {"INV-103", "acme", 5, 300}, {"00104", "gamma", 1, 40}, {null, "stray", 1, 5}});
    private final XSSFWorkbook payments = book("Bank", new Object[][]{
            {"Date", "Reference", "Paid"},
            {"2026-01-05", 101, 60.05}, {"2026-01-09", 101, 40.05},
            {"2026-01-09", 102, 1250.50}, {"2026-01-10", "inv 103", 290}, {"2026-01-11", 999, 7}});

    private final Side left = new Side("Orders", List.of("A"), "D");
    private final Side right = new Side("Bank", List.of("B"), "C");

    @Test
    @DisplayName("finds what agrees, what is short and what is missing, adding up part payments")
    void compares() {
        Result result = Reconciler.compare(orders, payments, left, right, EXACT);

        assertThat(result.entries()).extracting(Entry::key, Entry::status).containsExactly(
                org.assertj.core.groups.Tuple.tuple("00101", Status.MATCHED),
                org.assertj.core.groups.Tuple.tuple("00102", Status.MATCHED),
                org.assertj.core.groups.Tuple.tuple("INV-103", Status.DIFFERENT),
                org.assertj.core.groups.Tuple.tuple("00104", Status.ONLY_LEFT),
                org.assertj.core.groups.Tuple.tuple("999", Status.ONLY_RIGHT));
        assertThat(result.entries().getFirst().rightRows()).containsExactly(2, 3);
        assertThat(result.entries().get(2).difference()).isEqualByComparingTo("10");
        assertThat(result.leftWithoutKey()).isEqualTo(1);
        assertThat(result.leftTotal()).isEqualByComparingTo("1690.6");
        assertThat(result.counts()).containsEntry(Status.MATCHED, 2);
    }

    @Test
    @DisplayName("a tolerance forgives a small gap; without an amount only presence is checked")
    void looser() {
        Options ten = new Options(BigDecimal.TEN, false);
        assertThat(Reconciler.compare(orders, payments, left, right, ten).counts()).containsEntry(Status.DIFFERENT, 0);
        Result presence = Reconciler.compare(orders, payments,
                new Side("Orders", List.of("A"), null), new Side("Bank", List.of("B"), null), EXACT);
        assertThat(presence.counts()).containsEntry(Status.MATCHED, 3);
        assertThat(presence.leftTotal()).isNull();
    }

    @Test
    @DisplayName("money out is negative on a statement and not on a bill")
    void signs() {
        XSSFWorkbook bills = book("S", new Object[][]{{"No", "Sum"}, {"a", 10}});
        XSSFWorkbook bank = book("S", new Object[][]{{"No", "Sum"}, {"a", -10}});
        Side side = new Side("S", List.of("A"), "B");
        assertThat(Reconciler.compare(bills, bank, side, side, EXACT).counts()).containsEntry(Status.DIFFERENT, 1);
        assertThat(Reconciler.compare(bills, bank, side, side, new Options(BigDecimal.ZERO, true)).counts())
                .containsEntry(Status.MATCHED, 1);
    }

    @Test
    @DisplayName("an amount that cannot be read is a difference to look at, never a silent zero")
    void unreadable() {
        XSSFWorkbook a = book("S", new Object[][]{{"No", "Sum"}, {"a", "n/a"}, {"b", null}, {"c", 1}});
        XSSFWorkbook b = book("S", new Object[][]{{"No", "Sum"}, {"a", 0}, {"b", 0}, {"c", 1}});
        Side side = new Side("S", List.of("A"), "B");
        assertThat(Reconciler.compare(a, b, side, side, EXACT).entries())
                .filteredOn(Entry::unreadable).extracting(Entry::key, Entry::status).containsExactly(
                        org.assertj.core.groups.Tuple.tuple("a", Status.DIFFERENT),
                        org.assertj.core.groups.Tuple.tuple("b", Status.DIFFERENT));
    }

    @Test
    @DisplayName("several columns together make a key when neither side has a number of its own")
    void compositeKey() {
        XSSFWorkbook a = book("S", new Object[][]{{"Day", "Who", "Sum"}, {"1", "x", 5}, {"1", "y", 6}});
        XSSFWorkbook b = book("S", new Object[][]{{"Who", "Day", "Sum"}, {"X", "1", 5}, {"y", "2", 6}});
        Result result = Reconciler.compare(a, b, new Side("S", List.of("A", "B"), "C"),
                new Side("S", List.of("B", "A"), "C"), EXACT);
        assertThat(result.counts()).containsEntry(Status.MATCHED, 1).containsEntry(Status.ONLY_LEFT, 1);
    }

    @Test
    @DisplayName("the columns to use are suggested from the values they share, not from their titles")
    void suggests() {
        var suggestion = Reconciler.suggest(orders, payments);
        assertThat(suggestion.left()).isEqualTo(left);
        assertThat(suggestion.right()).isEqualTo(right);

        XSSFWorkbook stranger = book("X", new Object[][]{{"Colour"}, {"red"}, {"blue"}});
        assertThat(Reconciler.suggest(orders, stranger).left()).isNull();
        assertThat(Reconciler.suggest(orders, stranger).rightSheets().getFirst().columns()).hasSize(1);
    }

    @Test
    @DisplayName("a choice that does not fit the files is refused in words")
    void refuses() {
        assertThatThrownBy(() -> Reconciler.compare(orders, payments, new Side("Orders", List.of("Z"), null),
                new Side("Bank", List.of("B"), null), EXACT)).hasMessageContaining("no column Z");
        assertThatThrownBy(() -> Reconciler.compare(orders, payments, new Side("Orders", List.of("A"), "D"),
                new Side("Bank", List.of("B"), null), EXACT)).hasMessageContaining("both sides");
    }

    @Test
    @DisplayName("the report holds the same answer, and text from a file stays text")
    void report() throws Exception {
        XSSFWorkbook a = book("S", new Object[][]{{"No"}, {"=1+1"}});
        Side side = new Side("S", List.of("A"), null);
        byte[] bytes = ReconcileReport.write(Reconciler.compare(a, a, side, side, EXACT), "a.xlsx", "b.xlsx");
        try (XSSFWorkbook report = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertThat(report.getSheet("Summary").getRow(0).getCell(1).getStringCellValue()).isEqualTo("a.xlsx");
            assertThat(report.getSheet("Matched").getRow(1).getCell(0).getStringCellValue()).isEqualTo("=1+1");
        }
    }

    private static XSSFWorkbook book(String name, Object[][] rows) {
        XSSFWorkbook workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet(name);
        for (int r = 0; r < rows.length; r++) {
            var row = sheet.createRow(r);
            for (int c = 0; c < rows[r].length; c++) {
                Object value = rows[r][c];
                if (value instanceof Number number) row.createCell(c).setCellValue(number.doubleValue());
                else if (value != null) row.createCell(c).setCellValue(String.valueOf(value));
            }
        }
        return workbook;
    }
}
