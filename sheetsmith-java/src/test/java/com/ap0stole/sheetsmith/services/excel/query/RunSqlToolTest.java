package com.ap0stole.sheetsmith.services.excel.query;

import com.ap0stole.sheetsmith.configs.ChatConfig;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.SQLException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The SQL comes from a model: what it can answer matters, and so does what it cannot reach. */
class RunSqlToolTest {

    private XSSFWorkbook workbook;

    @BeforeEach
    void open() {
        workbook = new XSSFWorkbook();
        var sheet = workbook.createSheet("Orders");
        row(sheet, 0, "Customer", "Amount", "amount");
        row(sheet, 1, "acme", 10d, "5");
        row(sheet, 2, "beta", 20.5d, "x");
        row(sheet, 3, "acme", 30d, null);
    }

    @AfterEach
    void close() throws Exception {
        workbook.close();
    }

    @Test
    @DisplayName("a sheet is a table typed by what its columns hold, with the Excel row kept")
    void schema() {
        SheetTables.Table table = SheetTables.read(workbook).getFirst();

        assertThat(table.columns()).extracting(SheetTables.Column::name)
                .containsExactly("Customer", "Amount", "amount_2");
        assertThat(table.columns()).extracting(SheetTables.Column::type)
                .containsExactly(SheetTables.Type.VARCHAR, SheetTables.Type.DOUBLE, SheetTables.Type.VARCHAR);
        assertThat(table.columns().get(2).textThatIsNumber()).isEqualTo(1);
        assertThat(table.rowNumbers()).containsExactly(2, 3, 4);
    }

    @Test
    void groupsAndRanks() throws SQLException {
        SqlMirror.Result result = query(
                "SELECT \"Customer\", SUM(\"Amount\") AS total FROM \"Orders\" GROUP BY 1 ORDER BY total DESC;", 50);

        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows().getFirst()).containsEntry("Customer", "acme").containsEntry("total", 40L);
    }

    @Test
    @DisplayName("only the allowed number of rows comes back, and the result says more exist")
    void rowLimit() throws SQLException {
        SqlMirror.Result result = query("SELECT * FROM \"Orders\"", 2);

        assertThat(result.rows()).hasSize(2);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    @DisplayName("one query cannot take more than the allowed share of the sheets")
    void shareOfTheSheet() {
        ChatConfig config = new ChatConfig();
        RunSqlTool tool = new RunSqlTool(config);
        var column = new SheetTables.Column("a", "A", SheetTables.Type.BIGINT, 0, 0, List.of());
        var small = new SheetTables.Table("s", List.of(column), List.of(), java.util.Collections.nCopies(100, new Object[1]), List.of());
        var large = new SheetTables.Table("l", List.of(column), List.of(), java.util.Collections.nCopies(100_000, new Object[1]), List.of());

        assertThat(tool.cellBudget(List.of(small))).isEqualTo(50);
        assertThat(tool.cellBudget(List.of(large))).isEqualTo(config.getMaxCells());
        assertThat(tool.cellBudget(List.of())).isEqualTo(RunSqlTool.MIN_CELLS);
    }

    @Test
    void aLongTextIsCut() throws SQLException {
        SqlMirror.Result result = query("SELECT repeat('a', 5000) AS t", 5);

        assertThat(String.valueOf(result.rows().getFirst().get("t"))).hasSize(SqlMirror.MAX_TEXT + 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DROP TABLE \"Orders\"",
            "COPY \"Orders\" TO 'out.csv'",
            "ATTACH 'other.db'",
            "SELECT 1; SET enable_external_access = true",
            ""
    })
    void anythingButOneReadIsRefused(String sql) {
        assertThatThrownBy(() -> query(sql, 5)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT * FROM read_text('pom.xml')",
            "SELECT * FROM read_csv('pom.xml')",
            "SELECT * FROM 'pom.xml'",
            "SELECT * FROM read_csv('https://example.com/a.csv')"
    })
    @DisplayName("a SELECT cannot read the server's files or call out")
    void noOutsideWorld(String sql) {
        assertThatThrownBy(() -> query(sql, 5)).isInstanceOf(SQLException.class);
    }

    private SqlMirror.Result query(String sql, int maxRows) throws SQLException {
        try (SqlMirror mirror = SqlMirror.of(SheetTables.read(workbook))) {
            return mirror.query(sql, maxRows, 300);
        }
    }

    private static void row(org.apache.poi.ss.usermodel.Sheet sheet, int index, Object... values) {
        var row = sheet.createRow(index);
        List<Object> list = java.util.Arrays.asList(values);
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) instanceof Number n) row.createCell(i).setCellValue(n.doubleValue());
            else if (list.get(i) != null) row.createCell(i).setCellValue(String.valueOf(list.get(i)));
        }
    }
}
