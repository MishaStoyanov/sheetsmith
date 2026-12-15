package com.ap0stole.sheetsmith.services;

import com.ap0stole.sheetsmith.domain.dto.DataAccessDto;
import com.ap0stole.sheetsmith.domain.dto.DataAccessDto.ColumnAccess;
import com.ap0stole.sheetsmith.domain.dto.DataAccessDto.SheetAccess;
import com.ap0stole.sheetsmith.domain.dto.DataAccessRequest;
import com.ap0stole.sheetsmith.domain.entity.DocumentSession;
import com.ap0stole.sheetsmith.domain.enums.ChatRole;
import com.ap0stole.sheetsmith.domain.exception.ApiException;
import com.ap0stole.sheetsmith.domain.exception.ErrorCode;
import com.ap0stole.sheetsmith.repository.DocumentSessionRepository;
import com.ap0stole.sheetsmith.services.excel.CellValues;
import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy;
import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy.HiddenColumn;
import com.ap0stole.sheetsmith.services.excel.access.HiddenCells;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Reads and changes what is kept from the model in one document. */
@Service
@RequiredArgsConstructor
public class DataAccessService {

    private final DocumentSessionService sessions;
    private final DocumentSessionRepository repository;
    private final SessionLockRegistry locks;

    public DataAccessDto get(String sessionId) {
        DocumentSession session = sessions.require(sessionId);
        return describe(session, sessions.accessPolicy(session));
    }

    /** Under the session's lock: a turn in progress finishes under the rules it started with. */
    public DataAccessDto update(String sessionId, DataAccessRequest request) {
        List<HiddenColumn> hidden = request.hidden().stream()
                .map(h -> new HiddenColumn(h.sheet(), h.column())).distinct().toList();
        return locks.withSession(sessionId, () -> {
            DocumentSession session = sessions.require(sessionId);
            DataAccessDto result = describe(session,
                    new AccessPolicy(sessions.accessPolicy(session).mode(), hidden));
            if (!result.missing().isEmpty()) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR,
                        "Not in this document: " + names(result.missing()), "hidden");
            }
            if (hidden.equals(session.getHiddenColumns())) {
                return result;
            }
            session.setHiddenColumns(hidden);
            session.setAccessChangedAt(LocalDateTime.now(ZoneId.systemDefault()));
            repository.save(session);
            sessions.note(session, ChatRole.SYSTEM, "Hidden from the AI: " + (hidden.isEmpty() ? "nothing" : names(hidden)) + ".", null);
            return result;
        });
    }

    private DataAccessDto describe(DocumentSession session, AccessPolicy policy) {
        try (InputStream in = Files.newInputStream(sessions.currentPath(session));
             XSSFWorkbook workbook = new XSSFWorkbook(in)) {
            HiddenCells hidden = HiddenCells.in(workbook, policy);
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            List<SheetAccess> sheets = new ArrayList<>();
            for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
                sheets.add(new SheetAccess(workbook.getSheetName(s), hidden.closed(s),
                        columns(workbook, s, hidden, evaluator)));
            }
            return new DataAccessDto(policy.mode(), sheets, hidden.missing());
        } catch (IOException e) {
            throw new ApiException(ErrorCode.PROCESSING_ERROR, "Could not read the document: " + e.getMessage());
        }
    }

    private static List<ColumnAccess> columns(XSSFWorkbook workbook, int sheet, HiddenCells hidden,
                                              FormulaEvaluator evaluator) {
        List<ColumnAccess> columns = new ArrayList<>();
        Row header = HiddenCells.headerRow(workbook.getSheetAt(sheet), evaluator);
        if (header == null) {
            return columns;
        }
        for (Cell cell : header) {
            String title = HiddenCells.title(CellValues.of(cell, evaluator));
            if (!title.isEmpty()) {
                columns.add(new ColumnAccess(title, CellReference.convertNumToColString(cell.getColumnIndex()),
                        hidden.hidesColumn(sheet, cell.getColumnIndex())));
            }
        }
        return columns;
    }

    private static String names(List<HiddenColumn> columns) {
        return columns.stream()
                .map(c -> c.column() == null ? "all of " + c.sheet() : c.sheet() + " · " + c.column())
                .collect(Collectors.joining(", "));
    }
}
