package com.ap0stole.sheetsmith.services.excel.query;

import com.ap0stole.sheetsmith.domain.enums.DataMode;
import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy;
import com.ap0stole.sheetsmith.services.excel.access.ModelCopy;
import com.ap0stole.sheetsmith.services.excel.query.PersonalData.Found;
import com.ap0stole.sheetsmith.services.excel.query.PersonalData.Kind;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PersonalDataTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Contact | ann@example.com | EMAIL",
            "Notes | write to ann@example.com about it | EMAIL",
            "Account | GB82 WEST 1234 5698 7654 32 | IBAN",
            "Number | 4111 1111 1111 1111 | CARD",
            "Phone | 0501234567 | PHONE",
            "Who to call | +380 50 123 45 67 | PHONE",
            "Паспорт | КВ123456 | DOCUMENT",
            "Date of birth | 1990-01-02 | BIRTH_DATE",
            "Зарплата | 1000 | SALARY"})
    @DisplayName("knows it by the values, or by the title where the values have no shape")
    void found(String title, String value, Kind kind) {
        assertThat(PersonalData.in(book(title, value))).extracting(Found::kind).containsExactly(kind);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Order | 4111111111111112", "Order ID | 0501234567", "Account | GB00 WEST 1234 5698 7654 32",
            "Total | 1250.50", "Date | 2026-01-02", "Hotel | Grand", "Cardinality | 5", "Placement | north"})
    @DisplayName("leaves ordinary columns alone")
    void ordinary(String title, String value) {
        assertThat(PersonalData.in(book(title, value))).isEmpty();
    }

    @Test
    @DisplayName("a column without a title is hidden by its letter")
    void untitled() throws Exception {
        XSSFWorkbook workbook = book("Name", "ann");
        workbook.getSheetAt(0).getRow(1).createCell(1).setCellValue("ann@example.com");
        workbook.getSheetAt(0).getRow(0).createCell(2).setCellValue("Name");
        workbook.getSheetAt(0).getRow(1).createCell(2).setCellValue("bob@example.com");
        List<Found> found = PersonalData.in(workbook);
        assertThat(found).extracting(Found::title).containsExactly("(column B)", "(column C)");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        AccessPolicy policy = new AccessPolicy(DataMode.FULL,
                found.stream().map(f -> new AccessPolicy.HiddenColumn("S", f.title())).toList());
        try (XSSFWorkbook copy = ModelCopy.open(new ByteArrayInputStream(out.toByteArray()), policy)) {
            assertThat(SheetTables.read(copy).getFirst().columns()).extracting(SheetTables.Column::name)
                    .containsExactly("Name");
        }
    }

    private static XSSFWorkbook book(String title, String value) {
        XSSFWorkbook workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet("S");
        sheet.createRow(0).createCell(0).setCellValue(title);
        sheet.createRow(1).createCell(0).setCellValue(value);
        return workbook;
    }
}
