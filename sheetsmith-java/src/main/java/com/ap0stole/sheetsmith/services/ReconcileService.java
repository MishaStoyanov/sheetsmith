package com.ap0stole.sheetsmith.services;

import com.ap0stole.sheetsmith.domain.dto.ReconcileRequest;
import com.ap0stole.sheetsmith.domain.entity.DocumentSession;
import com.ap0stole.sheetsmith.domain.exception.ApiException;
import com.ap0stole.sheetsmith.domain.exception.ErrorCode;
import com.ap0stole.sheetsmith.services.excel.ReconcileReport;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler.Entry;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler.Result;
import lombok.RequiredArgsConstructor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Checks two open documents against each other. Neither is changed. */
@Service
@RequiredArgsConstructor
public class ReconcileService {

    /** Of each kind; the counts are complete and the report holds every row. */
    static final int MAX_LISTED = 200;

    private final DocumentSessionService sessions;

    private interface Reading<T> {
        T of(XSSFWorkbook left, XSSFWorkbook right) throws IOException;
    }

    public Reconciler.Suggestion suggest(String leftId, String rightId) {
        return read(sessions.require(leftId), sessions.require(rightId), Reconciler::suggest);
    }

    public Result compare(ReconcileRequest request) {
        Result whole = run(request);
        Map<Reconciler.Status, Integer> listed = new EnumMap<>(Reconciler.Status.class);
        List<Entry> shown = new ArrayList<>();
        for (Entry entry : whole.entries()) {
            if (listed.merge(entry.status(), 1, Integer::sum) <= MAX_LISTED) {
                shown.add(entry);
            }
        }
        return new Result(shown, whole.counts(), whole.leftTotal(), whole.rightTotal(),
                whole.leftWithoutKey(), whole.rightWithoutKey());
    }

    public byte[] report(ReconcileRequest request) {
        try {
            return ReconcileReport.write(run(request),
                    sessions.require(request.left().sessionId()).getOriginalFilename(),
                    sessions.require(request.right().sessionId()).getOriginalFilename());
        } catch (IOException e) {
            throw new ApiException(ErrorCode.PROCESSING_ERROR, "Could not write the report: " + e.getMessage());
        }
    }

    private Result run(ReconcileRequest request) {
        BigDecimal tolerance = request.tolerance() == null ? BigDecimal.ZERO : request.tolerance();
        return read(sessions.require(request.left().sessionId()), sessions.require(request.right().sessionId()),
                (left, right) -> Reconciler.compare(left, right, side(request.left()), side(request.right()),
                        new Reconciler.Options(tolerance, request.ignoreSign())));
    }

    private static Reconciler.Side side(ReconcileRequest.Side side) {
        String amount = side.amount() == null || side.amount().isBlank() ? null : side.amount();
        return new Reconciler.Side(side.sheet(), side.keys(), amount);
    }

    private <T> T read(DocumentSession left, DocumentSession right, Reading<T> reading) {
        try (InputStream a = Files.newInputStream(sessions.currentPath(left));
             InputStream b = Files.newInputStream(sessions.currentPath(right));
             XSSFWorkbook first = new XSSFWorkbook(a);
             XSSFWorkbook second = new XSSFWorkbook(b)) {
            return reading.of(first, second);
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, e.getMessage());
        } catch (IOException e) {
            throw new ApiException(ErrorCode.PROCESSING_ERROR, "Could not read the documents: " + e.getMessage());
        }
    }
}
