package com.ap0stole.sheetsmith.services.excel.query;

import com.ap0stole.sheetsmith.configs.ChatConfig;
import com.ap0stole.sheetsmith.configs.ConditionalOnChatEnabled;
import com.ap0stole.sheetsmith.services.excel.StepTense;
import lombok.RequiredArgsConstructor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * One read-only SQL query over the sheets, as the turn has left them so far.
 */
@Component
@ConditionalOnChatEnabled
@RequiredArgsConstructor
public class RunSqlTool implements QueryTool {

    static final int MIN_CELLS = 20;

    private final ChatConfig chatConfig;

    @Override
    public String getType() {
        return "RUN_SQL";
    }

    @Override
    public String promptSpec() {
        return """
                RUN_SQL
                   Keys: "sql" — one DuckDB SELECT (or WITH ... SELECT), no ";"
                   Each sheet is a table named after it; quote names: SELECT "Total" FROM "Orders".
                   Every table also has "_row", the Excel row number. Use TRY_CAST for numbers stored as text.
                   Prefer it for grouping, joins between sheets, duplicates and rankings. At most %d rows come
                   back, so aggregate instead of listing.
                   Example: {"tool": "RUN_SQL", "args": {"sql": "SELECT \\"Region\\", SUM(\\"Total\\") AS total FROM \\"Sales\\" GROUP BY 1 ORDER BY total DESC LIMIT 5"}}"""
                .formatted(chatConfig.getMaxRows());
    }

    @Override
    public QueryResult execute(XSSFWorkbook workbook, Map<String, Object> properties) throws IOException {
        String sql = QuerySupport.propString(properties, "sql");
        List<SheetTables.Table> tables = TurnTables.of(workbook);
        try (SqlMirror mirror = SqlMirror.of(tables)) {
            SqlMirror.Result result = mirror.query(sql, chatConfig.getMaxRows(), cellBudget(tables));
            String summary = "%d row(s)%s".formatted(result.rows().size(),
                    result.truncated() ? ", more were left out" : "");
            return new QueryResult(summary, result);
        } catch (SQLException e) {
            // DuckDB's own message names the wrong column or type, which is what the model needs to retry.
            List<String> hidden = tables.stream().flatMap(t -> t.hidden().stream()).toList();
            throw new IOException(hidden.isEmpty() ? e.getMessage()
                    : e.getMessage() + "\nHidden from the AI, so not there to query: " + String.join(", ", hidden), e);
        }
    }

    /**
     * The same two ceilings as READ_RANGE: a fixed number of cells, and a share of what the sheets
     * hold, so that on a small workbook one query cannot return all of it. A small floor keeps an
     * answer to a question about a tiny sheet possible.
     */
    int cellBudget(List<SheetTables.Table> tables) {
        long held = tables.stream().mapToLong(t -> (long) t.rows().size() * t.columns().size()).sum();
        long share = (long) (held * chatConfig.getMaxReadShare());
        return (int) Math.max(MIN_CELLS, Math.min(chatConfig.getMaxCells(), share));
    }

    @Override
    public String describe(Map<String, Object> properties, StepTense tense) {
        return QuerySupport.verb(tense, "Run", "Ran") + " a query over the sheets";
    }
}
