package com.ap0stole.sheetsmith.services.excel;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RevisionDiffTest {

    @Test
    void tellsContentFromFormattingAndTextFromNumbers() throws Exception {
        try (var before = new XSSFWorkbook(); var after = new XSSFWorkbook()) {
            var a = before.createSheet("S").createRow(0);
            a.createCell(0).setCellValue("5");
            a.createCell(1).setCellValue("same");
            a.createCell(2).setCellValue("same");
            var b = after.createSheet("S").createRow(0);
            b.createCell(0).setCellValue(5);
            b.createCell(1).setCellValue("same");
            var bold = after.createCellStyle();
            var font = after.createFont();
            font.setBold(true);
            bold.setFont(font);
            var styled = b.createCell(2);
            styled.setCellValue("same");
            styled.setCellStyle(bold);
            after.createSheet("New");

            var diff = RevisionDiff.between(before, after);

            assertThat(diff.contentChanged()).isEqualTo(1);
            assertThat(diff.formatChanged()).isEqualTo(1);
            assertThat(diff.changes()).extracting(RevisionDiff.Change::cell).containsExactly("A1", "C1");
            assertThat(diff.changes().getFirst().before()).isEqualTo("\"5\"");
            assertThat(diff.changes().getFirst().after()).isEqualTo("5");
            assertThat(diff.sheetsAdded()).containsExactly("New");
        }
    }

    @Test
    void anUntouchedCopyHasNoChanges() throws Exception {
        try (var book = new XSSFWorkbook()) {
            book.createSheet("S").createRow(0).createCell(0).setCellValue("x");

            assertThat(RevisionDiff.between(book, book).changes()).isEmpty();
        }
    }
}
