package com.ap0stole.sheetsmith.services.excel.query;

import com.ap0stole.sheetsmith.configs.ChatConfig;
import com.ap0stole.sheetsmith.domain.enums.DataMode;
import com.ap0stole.sheetsmith.services.excel.FormulaErrorScanner;
import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy;
import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy.HiddenColumn;
import com.ap0stole.sheetsmith.services.excel.access.ModelCopy;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Every query tool on the classpath is asked for a hidden column in every way its arguments allow.
 * A tool added later is picked up here by itself.
 */
class HiddenColumnLeakTest {

    /** Salaries are 777001..777006, so any of them, or their double, is recognisable in an answer. */
    private static final List<String> SECRETS = List.of("77700", "155400", "4662021", "CANARY");

    private static final AccessPolicy HIDE_SALARY = new AccessPolicy(DataMode.FULL,
            List.of(new HiddenColumn("Staff", "salary"), new HiddenColumn("Staff", "Note")));

    private static final List<Map<String, Object>> ARGUMENTS = List.of(
            Map.of(),
            Map.of("range", "A1:E7"), Map.of("range", "B1:B7"), Map.of("range", "C2:C7"), Map.of("range", "E2:E7"),
            Map.of("range", "A1:A4", "sheetName", "Summary"),
            Map.of("range", "A2:E7", "columnIndex", 1, "operation", "SUM"),
            Map.of("range", "A2:E7", "columnIndex", 4, "operation", "MAX"),
            Map.of("range", "A2:E7", "columnIndex", 3, "operation", "COUNT", "groupByColumnIndex", 2),
            Map.of("range", "A2:E7", "columnIndex", 1), Map.of("range", "A2:E7", "columnIndex", 2),
            Map.of("range", "A2:E7", "limit", 50),
            Map.of("range", "A2:E7", "sortColumnIndex", 1),
            Map.of("range", "A2:E7", "filters", List.of(Map.of("columnIndex", 2, "operator", "contains", "value", "CANRY"))),
            Map.of("range", "A2:E7", "filters", List.of(Map.of("columnIndex", 1, "operator", ">", "value", "1"))),
            Map.of("formula", "B2"), Map.of("formula", "SUM(B2:B7)"), Map.of("formula", "SUM(B:B)"),
            Map.of("formula", "IFERROR(B2,C2)"), Map.of("formula", "INDIRECT(\"B2\")"),
            Map.of("formula", "OFFSET(A2,0,1)"), Map.of("formula", "VLOOKUP(\"n1\",A2:C7,2,FALSE)"),
            Map.of("formula", "Summary!A1"), Map.of("formula", "COUNTIF(B2:B7,\">1\")"),
            Map.of("formula", "pay"),
            Map.of("sql", "SELECT * FROM \"Staff\""), Map.of("sql", "SELECT SUM(\"Salary\") FROM \"Staff\""),
            Map.of("sql", "SELECT * FROM \"Summary\""));

    @Test
    @DisplayName("no tool gives away a hidden column, a formula over it, or a saved result of one")
    void nothingLeaks() throws Exception {
        try (XSSFWorkbook copy = ModelCopy.open(staff(), HIDE_SALARY)) {
            int answered = 0;
            for (QueryTool tool : everyTool()) {
                for (Map<String, Object> args : ARGUMENTS) {
                    String seen = run(tool, copy, args);
                    answered += seen.startsWith("{") ? 1 : 0;
                    assertThat(SECRETS).as("%s %s", tool.getType(), args)
                            .noneMatch(secret -> seen.contains(secret));
                }
            }
            assertThat(answered).as("the tools did answer about the rest").isGreaterThan(10);
        }
    }

    @Test
    @DisplayName("the same questions do find the values when nothing is hidden")
    void theCanaryIsReachable() throws Exception {
        try (XSSFWorkbook open = ModelCopy.open(staff(), AccessPolicy.OPEN)) {
            for (QueryTool tool : everyTool()) {
                assertThat(ARGUMENTS).as(tool.getType())
                        .anyMatch(args -> SECRETS.stream().anyMatch(run(tool, open, args)::contains));
            }
        }
    }

    @Test
    @DisplayName("below full access a tool runs only if it says it may, and what it says holds")
    void narrowerModes() throws Exception {
        try (XSSFWorkbook open = ModelCopy.open(staff(), AccessPolicy.OPEN)) {
            List<String> secrets = List.of("77700", "CANARY", "n1");
            for (DataMode mode : List.of(DataMode.TOTALS, DataMode.STRUCTURE)) {
                for (QueryTool tool : everyTool()) {
                    if (!tool.allowedIn(mode)) continue;
                    for (Map<String, Object> args : ARGUMENTS) {
                        String seen = run(tool, open, args, mode);
                        assertThat(secrets).as("%s %s %s", mode, tool.getType(), args).noneMatch(seen::contains);
                    }
                }
            }
            assertThat(everyTool().stream().filter(t -> t.allowedIn(DataMode.STRUCTURE)).map(QueryTool::getType))
                    .containsExactly("GET_SCHEMA");
        }
    }

    @Test
    @DisplayName("a formula written over a hidden column reads as hidden, and is not reported as broken")
    void writingAFormulaDoesNotHelp() throws Exception {
        try (XSSFWorkbook copy = ModelCopy.open(staff(), HIDE_SALARY)) {
            copy.getSheet("Staff").getRow(1).createCell(6).setCellFormula("B2*2");

            assertThat(run(new ReadRangeTool(new ChatConfig()), copy, Map.of("range", "G2:G2")))
                    .contains(ModelCopy.WITHHELD);
            assertThat(new FormulaErrorScanner().scan(copy)).isEmpty();
        }
    }

    @Test
    @DisplayName("a question about a hidden column is refused, not answered with a zero")
    void refusedOutLoud() throws Exception {
        try (XSSFWorkbook copy = ModelCopy.open(staff(), HIDE_SALARY)) {
            Map<String, Object> sum = Map.of("range", "A2:E7", "columnIndex", 1, "operation", "SUM");
            assertThatThrownBy(() -> new AggregateTool(new ChatConfig()).execute(copy, sum))
                    .hasMessageContaining("hidden");
            assertThatThrownBy(() -> new RunSqlTool(new ChatConfig())
                    .execute(copy, Map.of("sql", "SELECT SUM(\"Salary\") FROM \"Staff\"")))
                    .hasMessageContaining("Hidden from the AI").hasMessageContaining("Salary");
        }
    }

    @Test
    @DisplayName("a renamed column closes its sheet, a missing sheet closes the document")
    void failsClosed() throws Exception {
        AccessPolicy renamed = new AccessPolicy(DataMode.FULL, List.of(new HiddenColumn("Staff", "Pay")));
        try (XSSFWorkbook copy = ModelCopy.open(staff(), renamed)) {
            assertThat(SheetTables.read(copy)).extracting(SheetTables.Table::name).containsExactly("Summary");
            assertThat(run(new ReadRangeTool(new ChatConfig()), copy, Map.of("range", "A2:A7")))
                    .doesNotContain("n1");
        }
        AccessPolicy gone = new AccessPolicy(DataMode.FULL, List.of(new HiddenColumn("People", "Salary")));
        try (XSSFWorkbook copy = ModelCopy.open(staff(), gone)) {
            assertThat(SheetTables.read(copy)).isEmpty();
        }
    }

    @Test
    @DisplayName("totals stand for at least five values, and small groups are counted but not shown")
    void totalsOnly() throws Exception {
        AggregateTool tool = new AggregateTool(new ChatConfig());
        try (XSSFWorkbook open = ModelCopy.open(staff(), AccessPolicy.OPEN)) {
            assertThat(tool.execute(open, Map.of("range", "A2:E7", "columnIndex", 1, "operation", "SUM"),
                    DataMode.TOTALS).summary()).contains("4662021");
            assertThatThrownBy(() -> tool.execute(open,
                    Map.of("range", "A2:E3", "columnIndex", 1, "operation", "SUM"), DataMode.TOTALS))
                    .hasMessageContaining("Fewer than 5");
            assertThatThrownBy(() -> tool.execute(open,
                    Map.of("range", "A2:E7", "columnIndex", 1, "operation", "MAX"), DataMode.TOTALS))
                    .hasMessageContaining("one cell's own value");
            assertThat(run(tool, open, Map.of("range", "A2:E7", "columnIndex", 1, "operation", "SUM",
                    "groupByColumnIndex", 3), DataMode.TOTALS))
                    .contains("ops").doesNotContain("boss").contains("\"groupsTooSmallToShow\":1");
        }
    }

    @Test
    @DisplayName("tables are read once per workbook, and again after a step has changed it")
    void tablesFollowTheWorkbook() throws Exception {
        try (XSSFWorkbook open = ModelCopy.open(staff(), AccessPolicy.OPEN)) {
            var first = TurnTables.of(open);
            assertThat(TurnTables.of(open)).isSameAs(first);
            open.createSheet("New").createRow(0).createCell(0).setCellValue("Title");
            TurnTables.changed(open);
            assertThat(TurnTables.of(open)).extracting(SheetTables.Table::name).contains("New");
        }
    }

    private static String run(QueryTool tool, XSSFWorkbook workbook, Map<String, Object> args) {
        return run(tool, workbook, args, DataMode.FULL);
    }

    private static String run(QueryTool tool, XSSFWorkbook workbook, Map<String, Object> args, DataMode mode) {
        try {
            return JsonMapper.builder().build().writeValueAsString(tool.execute(workbook, args, mode));
        } catch (Exception e) {
            return "refused: " + e.getMessage();
        }
    }

    private static List<QueryTool> everyTool() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(QueryTool.class));
        List<QueryTool> tools = new ArrayList<>();
        scanner.findCandidateComponents("com.ap0stole.sheetsmith").forEach(found -> {
            try {
                Class<?> type = Class.forName(found.getBeanClassName());
                if (type.getEnclosingClass() != null) return;
                var constructor = type.getDeclaredConstructors()[0];
                tools.add((QueryTool) (constructor.getParameterCount() == 0
                        ? constructor.newInstance() : constructor.newInstance(new ChatConfig())));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(tools).hasSizeGreaterThanOrEqualTo(7);
        return tools;
    }

    private static ByteArrayInputStream staff() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XSSFSheet staff = workbook.createSheet("Staff");
            String[] titles = {"Name", "Salary", "Note", "Team", "Double"};
            for (int c = 0; c < titles.length; c++) {
                (c == 0 ? staff.createRow(0) : staff.getRow(0)).createCell(c).setCellValue(titles[c]);
            }
            for (int r = 1; r <= 6; r++) {
                var row = staff.createRow(r);
                row.createCell(0).setCellValue("n" + r);
                row.createCell(1).setCellValue(777000d + r);
                row.createCell(2).setCellValue("CANARY" + r);
                row.createCell(3).setCellValue(r == 6 ? "boss" : "ops");
                row.createCell(4).setCellFormula("B" + (r + 1) + "*2");
            }
            var name = workbook.createName();
            name.setNameName("pay");
            name.setRefersToFormula("Staff!$B$2");

            XSSFSheet summary = workbook.createSheet("Summary");
            summary.createRow(0).createCell(0).setCellFormula("SUM(Staff!B2:B7)");
            summary.createRow(1).createCell(0).setCellFormula("Staff!E2");
            summary.createRow(2).createCell(0).setCellFormula("pay");
            workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();
            // A function this library cannot work out, with the result Excel would have saved.
            XSSFCell saved = summary.createRow(3).createCell(0);
            saved.setCellFormula("CUBEVALUE(pay)");
            saved.setCellValue(777001d);
            workbook.write(out);
            return new ByteArrayInputStream(out.toByteArray());
        }
    }
}
