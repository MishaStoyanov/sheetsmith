package com.ap0stole.sheetsmith.services.excel.query;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class HealthCheckTest {

    @Test
    @DisplayName("finds what is wrong per column and leaves identifiers alone")
    void findsProblems() throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Orders");
            String[][] rows = {
                    {"phone", "amount", "status", "ordered"},
                    {"5551234567", "10", "open", "2026-01-04"},
                    {"(555) 987-6543", "20", "OPEN", "2026-01-05"},
                    {"5551112222", "30", " open", "2026-01-06"},
                    {"5551112222", "30", " open", "2026-01-06"},
            };
            for (int r = 0; r < rows.length; r++) {
                var row = sheet.createRow(r);
                for (int c = 0; c < rows[r].length; c++) row.createCell(c).setCellValue(rows[r][c]);
            }

            List<HealthCheck.Finding> findings = new HealthCheck().check(workbook);

            assertThat(findings).extracting(HealthCheck.Finding::column, HealthCheck.Finding::problem)
                    .contains(
                            tuple("A", "Phone numbers in different formats"),
                            tuple("B", "Numbers stored as text"),
                            tuple("C", "Extra spaces"),
                            tuple("C", "The same value written in different cases"),
                            tuple("D", "Dates stored as text"),
                            tuple(null, "Duplicate rows"))
                    .doesNotContain(tuple("A", "Numbers stored as text"));
        }
    }

    @Test
    void aCleanSheetHasNothingToSay() throws Exception {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("S");
            sheet.createRow(0).createCell(0).setCellValue("n");
            sheet.createRow(1).createCell(0).setCellValue(1);

            assertThat(new HealthCheck().check(workbook)).isEmpty();
        }
    }
}
