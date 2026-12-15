package com.ap0stole.sheetsmith.services.excel.audit;

import org.apache.poi.ss.formula.FormulaParser;
import org.apache.poi.ss.formula.FormulaType;
import org.apache.poi.ss.formula.ptg.AbstractFunctionPtg;
import org.apache.poi.ss.formula.ptg.Area3DPxg;
import org.apache.poi.ss.formula.ptg.AreaPtgBase;
import org.apache.poi.ss.formula.ptg.AttrPtg;
import org.apache.poi.ss.formula.ptg.IntPtg;
import org.apache.poi.ss.formula.ptg.NumberPtg;
import org.apache.poi.ss.formula.ptg.OperationPtg;
import org.apache.poi.ss.formula.ptg.ParenthesisPtg;
import org.apache.poi.ss.formula.ptg.PercentPtg;
import org.apache.poi.ss.formula.ptg.Ptg;
import org.apache.poi.ss.formula.ptg.Pxg;
import org.apache.poi.ss.formula.ptg.Pxg3D;
import org.apache.poi.ss.formula.ptg.Ref3DPxg;
import org.apache.poi.ss.formula.ptg.RefPtgBase;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFEvaluationWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What a workbook's formulas are, what each one reads and is read by, and which look wrong. Formulas
 * filled down a column or along a row are one entry. Plain rules; no model is involved.
 */
public final class FormulaAudit {

    /** @param range where it stands, e.g. "D2:D60"; @param formula as the first cell has it */
    public record Formula(String sheet, String range, String formula, int cells, List<String> reads, List<String> usedBy) {
    }

    /** @param instruction what to ask the improve flow for; null when only a person can tell what is right */
    public record Finding(String sheet, String range, String problem, String instruction) {
    }

    /** @param total how many formulas there are, when that is more than are listed */
    public record Result(List<Formula> formulas, int total, List<Finding> findings) {
    }

    private static final int MAX_LISTED = 200;

    /** Fewer alike than this and a column has no pattern to break. */
    private static final int PATTERN = 4;

    /** Numbers that mean the same in every sheet: a percentage, months in a year, a sign. */
    private static final Set<String> ORDINARY = Set.of("0", "1", "-1", "2", "100", "12", "1000");

    private final XSSFWorkbook workbook;
    private final XSSFEvaluationWorkbook parsing;
    private final List<Finding> findings = new ArrayList<>();
    private final List<Block> blocks = new ArrayList<>();

    private record Located(int sheet, int firstRow, int lastRow, int firstColumn, int lastColumn) {

        boolean meets(Located other) {
            return sheet == other.sheet && firstRow <= other.lastRow && other.firstRow <= lastRow
                    && firstColumn <= other.lastColumn && other.firstColumn <= lastColumn;
        }
    }

    private static final class Parsed {
        private final Cell cell;
        private final Ptg[] tokens;
        private final String shape;

        private Parsed(Cell cell, Ptg[] tokens, String shape) {
            this.cell = cell;
            this.tokens = tokens;
            this.shape = shape;
        }
    }

    /** Neighbouring cells holding the same formula, filled. */
    private static final class Block {
        private final int sheet;
        private final Parsed first;
        private Parsed last;
        private int cells = 1;

        private Block(int sheet, Parsed first) {
            this.sheet = sheet;
            this.first = first;
            this.last = first;
        }

        private Located place() {
            return new Located(sheet, first.cell.getRowIndex(), last.cell.getRowIndex(),
                    first.cell.getColumnIndex(), last.cell.getColumnIndex());
        }
    }

    private FormulaAudit(XSSFWorkbook workbook) {
        this.workbook = workbook;
        this.parsing = XSSFEvaluationWorkbook.create(workbook);
    }

    public static Result of(XSSFWorkbook workbook) {
        FormulaAudit audit = new FormulaAudit(workbook);
        for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
            audit.sheet(s);
        }
        return audit.result();
    }

    private void sheet(int index) {
        Sheet sheet = workbook.getSheetAt(index);
        Map<Integer, List<Parsed>> columns = new TreeMap<>();
        for (Row row : sheet) {
            for (Cell cell : row) {
                if (cell.getCellType() == CellType.FORMULA) {
                    columns.computeIfAbsent(cell.getColumnIndex(), c -> new ArrayList<>()).add(parse(index, cell));
                }
            }
        }
        List<Block> found = new ArrayList<>();
        columns.values().forEach(column -> {
            found.addAll(down(index, column));
            pattern(sheet, column);
        });
        List<Block> joined = along(found);
        blocks.addAll(joined);
        FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
        evaluator.setIgnoreMissingWorkbooks(true);
        for (Block block : joined) {
            inspect(sheet, block);
        }
        errors(sheet, columns, evaluator);
    }

    // ── Reading ───────────────────────────────────────────────────────────────

    private Parsed parse(int sheet, Cell cell) {
        try {
            Ptg[] tokens = FormulaParser.parse(cell.getCellFormula(), parsing, FormulaType.CELL, sheet, cell.getRowIndex());
            StringBuilder shape = new StringBuilder();
            for (Ptg token : tokens) {
                shape.append(shape(token, cell)).append('|');
            }
            return new Parsed(cell, tokens, shape.toString());
        } catch (RuntimeException _) {
            // A function this library does not know: it can be listed, not looked into.
            return new Parsed(cell, new Ptg[0], "?" + cell.getCellFormula());
        }
    }

    /** The token as it reads from its own cell, so "=B2*C2" in row 2 and "=B3*C3" in row 3 are the same. */
    private static String shape(Ptg token, Cell cell) {
        if (token instanceof RefPtgBase ref) {
            return sheetOf(token) + at(ref.getRow(), ref.isRowRelative(), cell.getRowIndex())
                    + at(ref.getColumn(), ref.isColRelative(), cell.getColumnIndex());
        }
        if (token instanceof AreaPtgBase area) {
            return sheetOf(token) + at(area.getFirstRow(), area.isFirstRowRelative(), cell.getRowIndex())
                    + at(area.getFirstColumn(), area.isFirstColRelative(), cell.getColumnIndex())
                    + at(area.getLastRow(), area.isLastRowRelative(), cell.getRowIndex())
                    + at(area.getLastColumn(), area.isLastColRelative(), cell.getColumnIndex());
        }
        if (token instanceof AbstractFunctionPtg function) {
            return function.getName() + function.getNumberOfOperands();
        }
        return token.toString();
    }

    private static String at(int index, boolean relative, int own) {
        return relative ? "[" + (index - own) + "]" : "$" + index;
    }

    private static String sheetOf(Ptg token) {
        return token instanceof Pxg named ? named.getSheetName() + "!" : "";
    }

    private static List<Block> down(int sheet, List<Parsed> column) {
        List<Block> found = new ArrayList<>();
        for (Parsed cell : column) {
            Block open = found.isEmpty() ? null : found.getLast();
            if (open != null && open.last.shape.equals(cell.shape)
                    && open.last.cell.getRowIndex() + 1 == cell.cell.getRowIndex()) {
                open.last = cell;
                open.cells++;
            } else {
                found.add(new Block(sheet, cell));
            }
        }
        return found;
    }

    /** A totals row is one formula too: single cells side by side are joined. */
    private static List<Block> along(List<Block> found) {
        Map<String, Block> open = new HashMap<>();
        List<Block> joined = new ArrayList<>();
        for (Block block : found) {
            if (block.cells == 1) {
                int row = block.first.cell.getRowIndex();
                int column = block.first.cell.getColumnIndex();
                Block left = open.remove(row + ":" + (column - 1) + block.first.shape);
                if (left != null) {
                    left.last = block.first;
                    left.cells++;
                    open.put(row + ":" + column + block.first.shape, left);
                    continue;
                }
                open.put(row + ":" + column + block.first.shape, block);
            }
            joined.add(block);
        }
        return joined;
    }

    // ── Checking ──────────────────────────────────────────────────────────────

    private void inspect(Sheet sheet, Block block) {
        String range = range(block);
        String formula = block.first.cell.getCellFormula();
        if (formula.contains("#REF!")) {
            add(sheet, range, "Refers to cells that no longer exist", null);
        }
        boolean elsewhere = formula.matches(".*\\[[^\\]]+][^\\]]*!.*");
        if (elsewhere) {
            add(sheet, range, "Reads another file", null);
        }
        Set<String> numbers = typedNumbers(block.first.tokens);
        if (!numbers.isEmpty()) {
            String list = String.join(", ", numbers);
            add(sheet, range, "Number typed into the formula: " + list,
                    "On sheet \"" + sheet.getSheetName() + "\", move " + list + " out of the formulas in " + range
                            + " into a labelled cell of its own and refer to that cell");
        }
        stopsShort(block, range);
    }

    /** Literals that take part in arithmetic or a comparison. An argument such as ROUND's 2 is not a rate. */
    private static Set<String> typedNumbers(Ptg[] tokens) {
        Set<String> found = new LinkedHashSet<>();
        Deque<String> operands = new ArrayDeque<>();
        for (Ptg token : tokens) {
            if (token instanceof ParenthesisPtg || token instanceof AttrPtg) {
                continue;
            }
            if (token instanceof OperationPtg operation) {
                List<String> taken = new ArrayList<>();
                for (int i = 0; i < operation.getNumberOfOperands() && !operands.isEmpty(); i++) {
                    taken.add(operands.pop());
                }
                boolean arithmetic = !(token instanceof AbstractFunctionPtg) && operation.getNumberOfOperands() == 2;
                if (arithmetic) {
                    taken.stream().filter(n -> !n.isEmpty() && !ORDINARY.contains(n)).forEach(found::add);
                }
                // A percent or a minus keeps a literal a literal: 20% is still a typed rate.
                boolean unary = !(token instanceof AbstractFunctionPtg) && operation.getNumberOfOperands() == 1;
                operands.push(unary && !taken.isEmpty() && !taken.getFirst().isEmpty()
                        ? taken.getFirst() + (token instanceof PercentPtg ? "%" : "") : "");
            } else if (token instanceof IntPtg number) {
                operands.push(String.valueOf(number.getValue()));
            } else if (token instanceof NumberPtg number) {
                operands.push(new BigDecimal(String.valueOf(number.getValue())).stripTrailingZeros().toPlainString());
            } else {
                operands.push("");
            }
        }
        return found;
    }

    /** SUM(B2:B8) with numbers going on in B9: rows were added and the total was not told. */
    private void stopsShort(Block block, String range) {
        if (block.cells > 1 && block.first.cell.getColumnIndex() == block.last.cell.getColumnIndex()) {
            return; // filled down, as a running total is: its range is meant to move
        }
        for (Ptg token : block.first.tokens) {
            if (!(token instanceof AreaPtgBase area) || area.getFirstRow() == area.getLastRow()) {
                continue;
            }
            Located place = locate(token, block.sheet);
            if (place == null) {
                continue;
            }
            Sheet source = workbook.getSheetAt(place.sheet);
            Cell last = cell(source, place.lastRow, place.firstColumn);
            Cell next = cell(source, place.lastRow + 1, place.firstColumn);
            if (next != null && last != null && next.getCellType() == CellType.NUMERIC
                    && last.getCellType() == CellType.NUMERIC) {
                add(block.first.cell.getSheet(), range, "Its range ends at row " + (place.lastRow + 1)
                        + ", but the numbers go on below", "Extend the range of the formula in " + range + " on sheet \""
                        + block.first.cell.getSheet().getSheetName() + "\" to the last row of the data");
            }
        }
    }

    /** One cell unlike the column around it is usually an accident, and the hardest kind to see. */
    private void pattern(Sheet sheet, List<Parsed> column) {
        Map<String, Integer> shapes = new HashMap<>();
        column.forEach(cell -> shapes.merge(cell.shape, 1, Integer::sum));
        var usual = shapes.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
        if (usual.getValue() < PATTERN) {
            return;
        }
        Map<Integer, Parsed> byRow = new LinkedHashMap<>();
        int from = -1;
        int to = -1;
        for (Parsed cell : column) {
            byRow.put(cell.cell.getRowIndex(), cell);
            if (cell.shape.equals(usual.getKey())) {
                from = from < 0 ? cell.cell.getRowIndex() : from;
                to = cell.cell.getRowIndex();
            }
        }
        int index = column.getFirst().cell.getColumnIndex();
        List<Finding> odd = new ArrayList<>();
        for (int r = from; r <= to; r++) {
            Parsed formula = byRow.get(r);
            Cell cell = cell(sheet, r, index);
            boolean typed = formula == null && cell != null && cell.getCellType() == CellType.NUMERIC;
            if (typed || (formula != null && !formula.shape.equals(usual.getKey()))) {
                String at = cell.getAddress().formatAsString();
                odd.add(new Finding(sheet.getSheetName(), at,
                        typed ? "A typed number where the column has a formula" : "Unlike the other formulas in its column",
                        "Make " + at + " on sheet \"" + sheet.getSheetName()
                                + "\" use the same formula as the rest of its column"));
            }
        }
        if (odd.size() * 5 <= usual.getValue()) {
            findings.addAll(odd);
        }
    }

    private void errors(Sheet sheet, Map<Integer, List<Parsed>> columns, FormulaEvaluator evaluator) {
        for (List<Parsed> column : columns.values()) {
            Map<String, CellRangeAddress> runs = new LinkedHashMap<>();
            for (Parsed cell : column) {
                String error = error(cell.cell, evaluator);
                if (error == null || cell.cell.getCellFormula().contains("#REF!")) {
                    continue;
                }
                int row = cell.cell.getRowIndex();
                int index = cell.cell.getColumnIndex();
                CellRangeAddress run = runs.get(error);
                if (run != null && run.getLastRow() + 1 == row) {
                    run.setLastRow(row);
                } else {
                    if (run != null) {
                        addError(sheet, error, run);
                    }
                    runs.put(error, new CellRangeAddress(row, row, index, index));
                }
            }
            runs.forEach((error, run) -> addError(sheet, error, run));
        }
    }

    private void addError(Sheet sheet, String error, CellRangeAddress run) {
        add(sheet, run.formatAsString(), error, null);
    }

    private static String error(Cell cell, FormulaEvaluator evaluator) {
        try {
            CellValue value = evaluator.evaluate(cell);
            if (value == null || value.getCellType() != CellType.ERROR) {
                return null;
            }
            FormulaError error = FormulaError.forInt(value.getErrorValue());
            return error == FormulaError.CIRCULAR_REF ? "Refers to itself" : "Shows " + error.getString();
        } catch (RuntimeException _) {
            return null;
        }
    }

    private void add(Sheet sheet, String range, String problem, String instruction) {
        Finding finding = new Finding(sheet.getSheetName(), range, problem, instruction);
        if (!findings.contains(finding)) {
            findings.add(finding);
        }
    }

    // ── What reads what ───────────────────────────────────────────────────────

    private Result result() {
        List<List<Located>> reads = blocks.stream().map(this::reads).toList();
        List<Formula> formulas = new ArrayList<>();
        for (int i = 0; i < blocks.size() && i < MAX_LISTED; i++) {
            Block block = blocks.get(i);
            Located own = block.place();
            List<String> users = new ArrayList<>();
            for (int j = 0; j < blocks.size(); j++) {
                if (j != i && reads.get(j).stream().anyMatch(own::meets)) {
                    users.add(name(blocks.get(j).sheet, range(blocks.get(j)), block.sheet));
                }
            }
            formulas.add(new Formula(workbook.getSheetName(block.sheet), range(block), "=" + block.first.cell.getCellFormula(),
                    block.cells, reads.get(i).stream().map(place -> name(place.sheet, text(place), block.sheet)).distinct().toList(),
                    users));
        }
        return new Result(formulas, blocks.size(), findings);
    }

    /** From what the first cell reads to what the last one does; alike formulas have alike tokens. */
    private List<Located> reads(Block block) {
        List<Located> places = new ArrayList<>();
        for (int i = 0; i < block.first.tokens.length; i++) {
            Located from = locate(block.first.tokens[i], block.sheet);
            Located to = locate(block.last.tokens[i], block.sheet);
            if (from != null && to != null) {
                places.add(new Located(from.sheet, Math.min(from.firstRow, to.firstRow), Math.max(from.lastRow, to.lastRow),
                        Math.min(from.firstColumn, to.firstColumn), Math.max(from.lastColumn, to.lastColumn)));
            }
        }
        return places;
    }

    private Located locate(Ptg token, int own) {
        int sheet = own;
        if (token instanceof Pxg3D named) {
            boolean external = (token instanceof Ref3DPxg ref && ref.getExternalWorkbookNumber() > 0)
                    || (token instanceof Area3DPxg area && area.getExternalWorkbookNumber() > 0);
            sheet = external ? -1 : workbook.getSheetIndex(named.getSheetName());
        }
        if (sheet < 0) {
            return null;
        }
        if (token instanceof RefPtgBase ref) {
            return new Located(sheet, ref.getRow(), ref.getRow(), ref.getColumn(), ref.getColumn());
        }
        return token instanceof AreaPtgBase area
                ? new Located(sheet, area.getFirstRow(), area.getLastRow(), area.getFirstColumn(), area.getLastColumn()) : null;
    }

    private static String range(Block block) {
        return text(block.place());
    }

    private static String text(Located place) {
        return new CellRangeAddress(place.firstRow, place.lastRow, place.firstColumn, place.lastColumn).formatAsString();
    }

    private String name(int sheet, String range, int from) {
        return sheet == from ? range : workbook.getSheetName(sheet) + "!" + range;
    }

    private static Cell cell(Sheet sheet, int row, int column) {
        Row found = sheet.getRow(row);
        return found == null ? null : found.getCell(column);
    }
}
