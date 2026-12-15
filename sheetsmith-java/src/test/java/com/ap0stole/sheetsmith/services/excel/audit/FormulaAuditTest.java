package com.ap0stole.sheetsmith.services.excel.audit;

import com.ap0stole.sheetsmith.services.excel.audit.FormulaAudit.Finding;
import com.ap0stole.sheetsmith.services.excel.audit.FormulaAudit.Formula;
import com.ap0stole.sheetsmith.services.excel.audit.FormulaAudit.Result;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FormulaAuditTest {

    private final XSSFWorkbook workbook = new XSSFWorkbook();

    /** Qty | Price | Total for rows 2..9, totals in row 11. */
    private XSSFSheet orders() {
        XSSFSheet sheet = workbook.createSheet("Orders");
        row(sheet, 1, "Qty", "Price", "Total");
        for (int r = 2; r <= 9; r++) row(sheet, r, r, r * 1.5, "=A" + r + "*B" + r);
        return sheet;
    }

    @Test
    @DisplayName("a filled column is one formula, with what it reads and what reads it")
    void dependencies() {
        XSSFSheet sheet = orders();
        row(sheet, 11, "=SUM(A2:A9)", "=SUM(B2:B9)", "=SUM(C2:C9)");
        row(workbook.createSheet("Report"), 1, "=Orders!C11");

        Result result = FormulaAudit.of(workbook);

        assertThat(result.formulas()).extracting(Formula::range).containsExactly("A11:C11", "C2:C9", "A1");
        Formula totals = result.formulas().get(1);
        assertThat(totals.reads()).containsExactly("A2:A9", "B2:B9");
        assertThat(totals.usedBy()).containsExactly("A11:C11");
        assertThat(totals.cells()).isEqualTo(8);
        assertThat(result.formulas().getFirst().usedBy()).containsExactly("Report!A1");
        assertThat(result.findings()).isEmpty();
    }

    @Test
    @DisplayName("one formula or number unlike the rest of its column is found; two patterns are not a mistake")
    void oddOnesOut() {
        XSSFSheet sheet = orders();
        sheet.getRow(3).getCell(2).setCellFormula("A4+B4");
        assertThat(problems()).containsExactly("C4 Unlike the other formulas in its column");

        sheet.getRow(3).getCell(2).setBlank();
        sheet.getRow(3).getCell(2).setCellValue(99);
        assertThat(problems()).containsExactly("C4 A typed number where the column has a formula");

        for (int r = 4; r <= 6; r++) sheet.getRow(r).getCell(2).setCellFormula("A" + (r + 1) + "+1");
        assertThat(problems()).noneMatch(p -> p.contains("column"));
    }

    @Test
    @DisplayName("a typed rate is found, and arguments and ordinary numbers are not")
    void typedNumbers() {
        XSSFSheet sheet = workbook.createSheet("S");
        row(sheet, 1, "a", "b");
        row(sheet, 2, 5, "=A2*0.2", "=ROUND(A2,3)", "=A2/100*12", "=IF(A2>350,A2*(1+20%),0)", "=VLOOKUP(A2,A:B,2,FALSE)");
        assertThat(problems()).containsExactlyInAnyOrder(
                "B2 Number typed into the formula: 0.2", "E2 Number typed into the formula: 350, 20%");
    }

    @Test
    @DisplayName("a total that stops before the numbers do")
    void stopsShort() {
        XSSFSheet sheet = orders();
        row(sheet, 11, "=SUM(A2:A7)", "=SUM(B2:B9)");
        assertThat(problems()).containsExactly("A11 Its range ends at row 7, but the numbers go on below");
        assertThat(FormulaAudit.of(workbook).findings().getFirst().instruction()).contains("A11").contains("Orders");
    }

    @Test
    @DisplayName("errors, lost references and loops; a run of the same error is one line")
    void broken() {
        XSSFSheet sheet = workbook.createSheet("S");
        row(sheet, 1, "n", "share");
        row(sheet, 2, 0, "=1/A2", "=#REF!+1", "=D2+1");
        row(sheet, 3, 0, "=1/A3");
        assertThat(problems()).contains("B2:B3 Shows #DIV/0!", "C2 Refers to cells that no longer exist", "D2 Refers to itself");
        assertThat(problems()).filteredOn(p -> p.startsWith("C2")).hasSize(1);
    }

    @Test
    @DisplayName("a function it does not know is listed and breaks nothing")
    void unknownFunction() {
        XSSFSheet sheet = workbook.createSheet("S");
        row(sheet, 1, 1);
        sheet.getRow(0).createCell(1).getCTCell().addNewF().setStringValue("_xlfn.LET(_xlpm.x,A1,_xlpm.x*3)");
        assertThat(FormulaAudit.of(workbook).total()).isEqualTo(1);
    }

    private java.util.List<String> problems() {
        return FormulaAudit.of(workbook).findings().stream().map((Finding f) -> f.range() + " " + f.problem()).toList();
    }

    private static void row(XSSFSheet sheet, int number, Object... values) {
        var row = sheet.createRow(number - 1);
        for (int c = 0; c < values.length; c++) {
            var cell = row.createCell(c);
            if (values[c] instanceof Number n) cell.setCellValue(n.doubleValue());
            else if (String.valueOf(values[c]).startsWith("=")) cell.setCellFormula(String.valueOf(values[c]).substring(1));
            else cell.setCellValue(String.valueOf(values[c]));
        }
    }
}
