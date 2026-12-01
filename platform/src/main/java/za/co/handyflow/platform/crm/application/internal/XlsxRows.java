package za.co.handyflow.platform.crm.application.internal;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads the first sheet of an .xlsx file into the same shape the CSV reader returns: one string array per
 * non-blank row, the first being the header. Every cell is read as the text Excel shows, so a date or a number
 * looks the way the person typed it. A formula gives the value it last worked out.
 *
 * It stops after {@code maxRows} rows, so a huge sheet is not read to the end only to be refused.
 */
public final class XlsxRows {
    private XlsxRows() {}

    public static List<String[]> read(byte[] bytes, int maxRows) {
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            if (workbook.getNumberOfSheets() == 0) return List.of();
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter(Locale.ENGLISH);
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            List<String[]> rows = new ArrayList<>();
            for (int i = sheet.getFirstRowNum(); i <= sheet.getLastRowNum() && rows.size() < maxRows; i++) {
                Row row = sheet.getRow(i);
                if (row == null || row.getLastCellNum() <= 0) continue;
                String[] fields = new String[row.getLastCellNum()];
                boolean any = false;
                for (int c = 0; c < fields.length; c++) {
                    Cell cell = row.getCell(c, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    String text = cell == null ? "" : formatter.formatCellValue(cell, evaluator).strip();
                    fields[c] = text;
                    if (!text.isEmpty()) any = true;
                }
                if (any) rows.add(fields);
            }
            return rows;
        } catch (Exception e) {
            throw new IllegalArgumentException("The file could not be read as an Excel workbook (.xlsx). Save it again from Excel, or export it as CSV.");
        }
    }
}
