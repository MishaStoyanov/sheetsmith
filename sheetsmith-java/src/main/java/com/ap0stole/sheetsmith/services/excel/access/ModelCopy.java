package com.ap0stole.sheetsmith.services.excel.access;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The document as the model is allowed to see it. Hidden values are taken out of the workbook
 * itself, below every tool, so a tool that has never heard of the policy cannot give one away, and
 * neither can a formula the model writes and then reads back.
 * <p>
 * Each hidden value is replaced by an Excel error rather than a blank, because errors spread: a
 * formula over a hidden cell becomes one too. Never save this copy.
 */
public final class ModelCopy extends XSSFWorkbook {

    /** What a hidden value reads as. */
    public static final String WITHHELD = "#WITHHELD";

    /** The rarest of Excel's errors, so a division by zero still reads as what it is. */
    private static final FormulaError MARK = FormulaError.NULL;

    private final AccessPolicy policy;

    private ModelCopy(InputStream in, AccessPolicy policy) throws IOException {
        super(in);
        this.policy = policy;
    }

    /** A plain workbook when nothing is hidden, so the ordinary case costs nothing. */
    public static XSSFWorkbook open(InputStream in, AccessPolicy policy) throws IOException {
        if (policy.hidden().isEmpty()) {
            return new XSSFWorkbook(in);
        }
        ModelCopy copy = new ModelCopy(in, policy);
        try {
            copy.withhold();
            return copy;
        } catch (RuntimeException e) {
            copy.close();
            throw e;
        }
    }

    /** The rule improve applies to the real file, so the chat does not propose what will be refused there. */
    public static void checkStep(XSSFWorkbook workbook, String type, Map<String, Object> properties) {
        if (workbook instanceof ModelCopy copy) {
            CopyGuard.check(copy, copy.policy, type, properties);
        }
    }

    /** Where the hidden columns are now; worked out anew, since an edit may have moved them. */
    public HiddenCells hiddenCells() {
        return HiddenCells.in(this, policy);
    }

    /** Whether an error code in this workbook means "hidden" rather than a broken formula. */
    public static boolean isWithheld(XSSFWorkbook workbook, int errorCode) {
        return workbook instanceof ModelCopy && (byte) errorCode == MARK.getCode();
    }

    private void withhold() {
        HiddenCells hidden = hiddenCells();
        List<Cell> cells = new ArrayList<>();
        each((sheet, cell) -> {
            if (hidden.hidesCell(sheet, cell.getRowIndex(), cell.getColumnIndex())
                    || (cell.getCellType() == CellType.FORMULA && hidden.readBy(cell.getCellFormula(), sheet))) {
                cells.add(cell);
            }
        });
        cells.forEach(ModelCopy::mark);

        // A formula that cannot be evaluated here would be read by its saved result, and that was
        // worked out while the hidden values were still in place.
        FormulaEvaluator evaluator = getCreationHelper().createFormulaEvaluator();
        List<Cell> unreadable = new ArrayList<>();
        each((sheet, cell) -> {
            if (cell.getCellType() != CellType.FORMULA) {
                return;
            }
            try {
                if (evaluator.evaluate(cell) == null) {
                    unreadable.add(cell);
                }
            } catch (RuntimeException _) {
                unreadable.add(cell);
            }
        });
        unreadable.forEach(ModelCopy::mark);
    }

    private static void mark(Cell cell) {
        if (cell.isPartOfArrayFormulaGroup()) {
            cell.getSheet().removeArrayFormula(cell);
        }
        cell.setBlank();
        cell.setCellErrorValue(MARK.getCode());
    }

    private interface Visitor {
        void visit(int sheet, Cell cell);
    }

    private void each(Visitor visitor) {
        for (int s = 0; s < getNumberOfSheets(); s++) {
            for (Row row : getSheetAt(s)) {
                for (Cell cell : row) {
                    if (cell.getCellType() != CellType.BLANK) {
                        visitor.visit(s, cell);
                    }
                }
            }
        }
    }
}
