package com.ap0stole.sheetsmith.services.excel.query;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class SheetTablesSparseTest {

    @Test
    @Timeout(value = 20, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void aCellInTheLastCornerOfASheetCostsOneCell() throws IOException {
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet("Far");
            sheet.createRow(0).createCell(0).setCellValue("h");
            sheet.createRow(1048575).createCell(16383).setCellValue(1);

            var table = SheetTables.read(workbook).getFirst();

            assertThat(table.rowNumbers()).containsExactly(1048576);
            assertThat(table.rows().getFirst()[16383]).isEqualTo(1L);
        }
    }
}
