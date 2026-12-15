package com.ap0stole.sheetsmith.services.excel;

import com.ap0stole.sheetsmith.services.excel.query.Reconciler.Entry;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler.Result;
import com.ap0stole.sheetsmith.services.excel.query.Reconciler.Status;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/** A comparison as a workbook: a summary, and a sheet for each way a key can come out. */
public final class ReconcileReport {

    private ReconcileReport() {
    }

    public static byte[] write(Result result, String leftName, String rightName) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle bold = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            bold.setFont(font);

            Sheet summary = workbook.createSheet("Summary");
            row(summary, null, "First file", leftName);
            row(summary, null, "Second file", rightName);
            for (Status status : Status.values()) {
                row(summary, null, title(status), result.counts().get(status));
            }
            row(summary, null, "Rows without a key, first file", result.leftWithoutKey());
            row(summary, null, "Rows without a key, second file", result.rightWithoutKey());
            row(summary, null, "Total, first file", result.leftTotal());
            row(summary, null, "Total, second file", result.rightTotal());
            summary.setColumnWidth(0, 34 * 256);
            summary.setColumnWidth(1, 40 * 256);

            for (Status status : Status.values()) {
                Sheet sheet = workbook.createSheet(title(status));
                row(sheet, bold, "Key", "Rows, first file", "Rows, second file", "Amount, first file",
                        "Amount, second file", "Difference", "Note");
                for (Entry entry : result.entries()) {
                    if (entry.status() == status) {
                        row(sheet, null, entry.key(), rows(entry.leftRows()), rows(entry.rightRows()),
                                entry.leftAmount(), entry.rightAmount(), entry.difference(),
                                entry.unreadable() ? "An amount is empty or not a number" : null);
                    }
                }
                sheet.createFreezePane(0, 1);
                for (int c = 0; c < 7; c++) {
                    sheet.setColumnWidth(c, (c == 0 ? 30 : 20) * 256);
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private static String title(Status status) {
        return switch (status) {
            case DIFFERENT -> "Different";
            case ONLY_LEFT -> "Only in the first";
            case ONLY_RIGHT -> "Only in the second";
            case MATCHED -> "Matched";
        };
    }

    private static String rows(List<Integer> rows) {
        return rows.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }

    private static void row(Sheet sheet, CellStyle style, Object... values) {
        Row row = sheet.createRow(sheet.getPhysicalNumberOfRows());
        for (int c = 0; c < values.length; c++) {
            Object value = values[c];
            if (value == null) {
                continue;
            }
            var cell = row.createCell(c);
            if (value instanceof BigDecimal || value instanceof Integer) {
                cell.setCellValue(((Number) value).doubleValue());
            } else {
                // A cell holds at most 32 767 characters, and a key can cover any number of rows.
                String text = String.valueOf(value);
                cell.setCellValue(text.length() <= 32_000 ? text : text.substring(0, 32_000) + "…");
            }
            if (style != null) {
                cell.setCellStyle(style);
            }
        }
    }
}
