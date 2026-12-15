package com.ap0stole.sheetsmith.services.excel.query;

import com.ap0stole.sheetsmith.configs.ConditionalOnChatEnabled;
import com.ap0stole.sheetsmith.domain.enums.DataMode;
import com.ap0stole.sheetsmith.services.excel.StepTense;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** What RUN_SQL can be asked about: the tables, their columns and a few values of each. */
@Component
@ConditionalOnChatEnabled
public class GetSchemaTool implements QueryTool {

    @Override
    public String getType() {
        return "GET_SCHEMA";
    }

    @Override
    public String promptSpec() {
        return """
                GET_SCHEMA
                   Keys: none
                   Returns every sheet as a SQL table: its column names, sheet letters, types, blank counts,
                   sample values and how many text values are really numbers. Call it before RUN_SQL.
                   Example: {"tool": "GET_SCHEMA", "args": {}}""";
    }

    @Override
    public boolean allowedIn(DataMode mode) {
        return true;
    }

    @Override
    public QueryResult execute(XSSFWorkbook workbook, Map<String, Object> properties) {
        return execute(workbook, properties, DataMode.FULL);
    }

    @Override
    public QueryResult execute(XSSFWorkbook workbook, Map<String, Object> properties, DataMode mode) {
        List<Map<String, Object>> tables = TurnTables.of(workbook).stream().map(table -> {
            Map<String, Object> described = new LinkedHashMap<>();
            described.put("table", table.name());
            described.put("rows", table.rows().size());
            described.put("columns", mode == DataMode.FULL ? table.columns()
                    : table.columns().stream().map(SheetTables.Column::withoutSamples).toList());
            if (!table.hidden().isEmpty()) {
                described.put("hiddenFromYou", table.hidden());
            }
            return described;
        }).toList();
        return new QueryResult("%d table(s)".formatted(tables.size()), tables);
    }

    @Override
    public String describe(Map<String, Object> properties, StepTense tense) {
        return QuerySupport.verb(tense, "Look", "Looked") + " at the structure of the sheets";
    }
}
