package com.ap0stole.sheetsmith.services.recipe;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a sheet's table sits: what its columns are called and where its rows end. Row and column
 * numbers are 0-based; {@code titles} has one entry per column from A, empty where there is no title.
 */
public record SheetShape(String name, int headerRow, int lastRow, List<String> titles) {

    static List<SheetShape> of(Workbook workbook) {
        DataFormatter format = new DataFormatter();
        List<SheetShape> shapes = new ArrayList<>();
        for (Sheet sheet : workbook) {
            Row header = null;
            int lastRow = -1;
            for (Row row : sheet) {
                boolean filled = false;
                for (Cell cell : row) {
                    if (!format.formatCellValue(cell).isBlank()) {
                        filled = true;
                        break;
                    }
                }
                if (filled) {
                    if (header == null) header = row;
                    lastRow = row.getRowNum();
                }
            }
            List<String> titles = new ArrayList<>();
            if (header != null) {
                for (int c = 0; c < header.getLastCellNum(); c++) {
                    Cell cell = header.getCell(c);
                    titles.add(cell == null ? "" : format.formatCellValue(cell).strip());
                }
                while (!titles.isEmpty() && titles.getLast().isEmpty()) titles.removeLast();
            }
            shapes.add(new SheetShape(sheet.getSheetName(), header == null ? 0 : header.getRowNum(),
                    lastRow, titles));
        }
        return shapes;
    }
}
