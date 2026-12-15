package com.ap0stole.sheetsmith.services;

import com.ap0stole.sheetsmith.domain.entity.DocumentSession;
import com.ap0stole.sheetsmith.domain.exception.ApiException;
import com.ap0stole.sheetsmith.domain.exception.ErrorCode;
import com.ap0stole.sheetsmith.llm.FormulaExplainer;
import com.ap0stole.sheetsmith.services.excel.CellValues;
import com.ap0stole.sheetsmith.services.excel.access.HiddenCells;
import com.ap0stole.sheetsmith.services.excel.audit.FormulaAudit;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** The formulas of an open document: checked by rules, explained by the model on request. */
@Service
@RequiredArgsConstructor
public class FormulaService {

    private final DocumentSessionService sessions;
    private final FormulaExplainer explainer;
    private final UsageRecorder usage;
    private final BudgetService budgets;
    private final Clock clock;

    public FormulaAudit.Result audit(String sessionId) {
        return read(sessions.require(sessionId), FormulaAudit::of);
    }

    public String explain(String sessionId, String sheetName, String address) {
        budgets.requireHeadroom();
        DocumentSession session = sessions.require(sessionId);
        String[] asked = read(session, workbook -> question(workbook, session, sheetName, address));
        LocalDateTime startedAt = LocalDateTime.now(clock);
        FormulaExplainer.Answer answer = explainer.explain(asked[0], asked[1]);
        // Without a prompt: it was a click, and would otherwise come back as a phrase the person often types.
        usage.chatlessPlan(session.getId(), session.getUser(), null, answer.usage(), answer.engine(), startedAt);
        return answer.text();
    }

    /** The formula, and the column titles that say what its references mean. */
    private String[] question(XSSFWorkbook workbook, DocumentSession session, String sheetName, String address) {
        XSSFSheet sheet = workbook.getSheet(sheetName);
        CellReference reference = new CellReference(address);
        Row row = sheet == null ? null : sheet.getRow(reference.getRow());
        Cell cell = row == null ? null : row.getCell(reference.getCol());
        if (cell == null || cell.getCellType() != CellType.FORMULA) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "There is no formula in " + address, "cell");
        }
        HiddenCells hidden = HiddenCells.in(workbook, sessions.accessPolicy(session));
        if (hidden.hidesColumn(workbook.getSheetIndex(sheet), cell.getColumnIndex())) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "This column is hidden from the AI", "cell");
        }
        StringBuilder context = new StringBuilder("It is in " + address + " on sheet \"" + sheetName + "\".\n");
        FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
        for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
            boolean own = workbook.getSheetAt(s) == sheet;
            if (!hidden.closed(s) && (own || cell.getCellFormula().contains(workbook.getSheetName(s)))) {
                context.append("Columns of \"").append(workbook.getSheetName(s)).append("\": ")
                        .append(String.join(", ", titles(workbook.getSheetAt(s), evaluator))).append('\n');
            }
        }
        return new String[]{"=" + cell.getCellFormula(), context.toString()};
    }

    private static List<String> titles(XSSFSheet sheet, FormulaEvaluator evaluator) {
        List<String> titles = new ArrayList<>();
        Row header = HiddenCells.headerRow(sheet, evaluator);
        if (header != null) {
            for (Cell cell : header) {
                String title = HiddenCells.title(CellValues.of(cell, evaluator));
                if (!title.isEmpty()) {
                    titles.add(CellReference.convertNumToColString(cell.getColumnIndex()) + " = " + title);
                }
            }
        }
        return titles;
    }

    private <T> T read(DocumentSession session, Function<XSSFWorkbook, T> reading) {
        try (InputStream in = Files.newInputStream(sessions.currentPath(session));
             XSSFWorkbook workbook = new XSSFWorkbook(in)) {
            return reading.apply(workbook);
        } catch (IOException e) {
            throw new ApiException(ErrorCode.PROCESSING_ERROR, "Could not read the document: " + e.getMessage());
        }
    }
}
