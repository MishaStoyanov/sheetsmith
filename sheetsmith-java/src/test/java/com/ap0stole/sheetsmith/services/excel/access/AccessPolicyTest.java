package com.ap0stole.sheetsmith.services.excel.access;

import com.ap0stole.sheetsmith.configs.ChatConfig;
import com.ap0stole.sheetsmith.domain.enums.DataMode;
import com.ap0stole.sheetsmith.services.SchemaExtractorService;
import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy.HiddenColumn;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What the planner is told, and which steps may not run, once something is hidden. */
class AccessPolicyTest {

    private static final AccessPolicy HIDE_NOTE = new AccessPolicy(DataMode.FULL,
            List.of(new HiddenColumn("Staff", "Note")));

    private final SchemaExtractorService schema = new SchemaExtractorService(new ChatConfig());
    private Path file;

    /** Name | Note | Pay, where C2 is =5000*1.1 beside a note and C3 sums it beside a label. */
    @BeforeEach
    void write(@TempDir Path dir) throws Exception {
        file = dir.resolve("staff.xlsx");
        try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(file)) {
            XSSFSheet sheet = workbook.createSheet("Staff");
            String[][] rows = {{"Name", "Note", "Pay"}, {"ann", "on leave", "=5000*1.1"}, {"Total", "sum of pay", "=C2"}};
            for (int r = 0; r < rows.length; r++) {
                var row = sheet.createRow(r);
                for (int c = 0; c < 3; c++) {
                    if (rows[r][c].startsWith("=")) row.createCell(c).setCellFormula(rows[r][c].substring(1));
                    else row.createCell(c).setCellValue(rows[r][c]);
                }
            }
            workbook.write(out);
        }
    }

    @Test
    @DisplayName("the planner keeps the title and type of a hidden column, and loses the labels read from it")
    void schemaWithAHiddenColumn() {
        assertThat(schema.extract(file.toString()).toPromptString()).contains("on leave");

        String prompt = schema.extract(file.toString(), HIDE_NOTE).toPromptString();
        assertThat(prompt).contains("Note (text, values hidden from you)").contains("5000*1.1")
                .doesNotContain("on leave").doesNotContain("sum of pay");
    }

    @Test
    @DisplayName("a formula inside a hidden column is not shown either, since it can hold the figure")
    void formulasInAHiddenColumn() {
        AccessPolicy hidePay = new AccessPolicy(DataMode.FULL, List.of(new HiddenColumn("Staff", "Pay")));
        assertThat(schema.extract(file.toString(), hidePay).toPromptString()).doesNotContain("5000");
    }

    @Test
    @DisplayName("a closed sheet does not give away its first row, which may no longer be titles")
    void closedSheet() {
        AccessPolicy closed = new AccessPolicy(DataMode.FULL, List.of(new HiddenColumn("Staff", null)));
        assertThat(schema.extract(file.toString(), closed).toPromptString())
                .contains("(column B)").doesNotContain("Note").doesNotContain("5000");
    }

    @Test
    @DisplayName("below full access no label is read out of a cell")
    void narrowModesSendNoLabels() {
        for (DataMode mode : List.of(DataMode.TOTALS, DataMode.STRUCTURE)) {
            assertThat(schema.extract(file.toString(), new AccessPolicy(mode, List.of())).toPromptString())
                    .contains("Note (text)").doesNotContain("on leave");
        }
    }

    @Test
    @DisplayName("a step that would copy hidden values elsewhere is refused; the same step elsewhere is not")
    void copiesAreRefused() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook(Files.newInputStream(file))) {
            for (Map<String, Object> group : List.<Map<String, Object>>of(
                    Map.of("range", "A1:C3", "groupBy", "b"), Map.of("range", "A1:C3", "groupBy", "2"),
                    Map.of("range", "B1:C3", "groupBy", 1, "sheetName", "Staff"))) {
                assertThatThrownBy(() -> CopyGuard.check(workbook, HIDE_NOTE, "GROUP_BY", group))
                        .hasMessageContaining("hidden from the AI");
            }
            assertThatThrownBy(() -> CopyGuard.check(workbook, HIDE_NOTE, "TRANSFORM_COLUMN",
                    Map.of("range", "$B$2:$B$3", "targetRange", "D2:D3"))).hasMessageContaining("Column B");

            try (XSSFWorkbook copy = ModelCopy.open(Files.newInputStream(file), HIDE_NOTE)) {
                assertThatThrownBy(() -> ModelCopy.checkStep(copy, "GROUP_BY",
                        Map.of("range", "A1:C3", "groupBy", "B"))).hasMessageContaining("hidden from the AI");
            }
            assertThatCode(() -> {
                ModelCopy.checkStep(workbook, "GROUP_BY", Map.of("range", "A1:C3", "groupBy", "B"));
                CopyGuard.check(workbook, HIDE_NOTE, "TRANSFORM_COLUMN", Map.of("range", "B2:B3"));
                CopyGuard.check(workbook, HIDE_NOTE, "GROUP_BY", Map.of("range", "A1:C3", "groupBy", "A"));
                CopyGuard.check(workbook, AccessPolicy.OPEN, "GROUP_BY", Map.of("range", "A1:C3", "groupBy", "B"));
            }).doesNotThrowAnyException();
        }
    }
}
