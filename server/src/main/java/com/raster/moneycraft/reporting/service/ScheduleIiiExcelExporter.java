package com.raster.moneycraft.reporting.service;

import com.raster.moneycraft.foundation.error.MoneyCraftException;
import com.raster.moneycraft.reporting.dto.ReportingDtos;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;

/**
 * Generates an authentic multi-sheet Apache POI (.xlsx) MCA Schedule III Division I / NCE
 * statutory workbook containing Balance Sheet, Statement of P&amp;L, Notes to Accounts,
 * and Unmapped Ledgers sheets using exact decimal string cells (zero binary floats).
 */
public final class ScheduleIiiExcelExporter {

    private ScheduleIiiExcelExporter() {
    }

    public static byte[] exportWorkbook(String companyName, ReportingDtos.ScheduleIiiReportDto report) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle headerStyle = wb.createCellStyle();
            Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);

            CellStyle boldStyle = wb.createCellStyle();
            Font boldFont = wb.createFont();
            boldFont.setBold(true);
            boldStyle.setFont(boldFont);

            String safeCompany = companyName == null || companyName.isBlank() ? "Company" : companyName;
            String compCol = report.comparativeAsOfDate() != null
                ? "As at " + report.comparativeAsOfDate()
                : "Comparative Period";
            String curCol = "As at " + report.asOfDate();

            // Sheet 1: Balance Sheet
            Sheet bsSheet = wb.createSheet("Balance Sheet");
            int r = 0;
            writeStyledRow(bsSheet, r++, boldStyle, safeCompany + " — MCA Schedule III Balance Sheet (" + report.entityFormat() + ")");
            writeStyledRow(bsSheet, r++, null, "As at: " + report.asOfDate(), "Rounding Scale: " + report.roundingScale(),
                "Balanced: " + report.isBalanced());
            r++;
            writeStyledRow(bsSheet, r++, headerStyle, "Line Code", "Section", "Particulars", "Note No.", curCol, compCol);
            for (ReportingDtos.ScheduleIiiLineDto line : report.balanceSheetLines()) {
                String indent = "  ".repeat(Math.max(0, line.indentLevel()));
                writeStyledRow(
                    bsSheet,
                    r++,
                    line.isSubtotal() ? boldStyle : null,
                    nullToEmpty(line.lineCode()),
                    nullToEmpty(line.section()),
                    indent + nullToEmpty(line.particulars()),
                    nullToEmpty(line.noteNo()),
                    nullToEmpty(line.currentAmount()),
                    nullToEmpty(line.comparativeAmount())
                );
            }
            r++;
            writeStyledRow(bsSheet, r++, boldStyle, "TOTAL_EQ_LIAB", "EQUITY_AND_LIABILITIES",
                "Total Equity and Liabilities", "", nullToEmpty(report.totalEquityAndLiabilities()), "");
            writeStyledRow(bsSheet, r, boldStyle, "TOTAL_ASSETS", "ASSETS",
                "Total Assets", "", nullToEmpty(report.totalAssets()), "");
            autoSizeColumns(bsSheet, 6);

            // Sheet 2: Statement of P&L
            Sheet pnlSheet = wb.createSheet("Statement of P&L");
            int p = 0;
            writeStyledRow(pnlSheet, p++, boldStyle, safeCompany + " — Statement of Profit and Loss (" + report.entityFormat() + ")");
            writeStyledRow(pnlSheet, p++, null, "Period Ending: " + report.asOfDate(), "Rounding Scale: " + report.roundingScale());
            p++;
            writeStyledRow(pnlSheet, p++, headerStyle, "Line Code", "Section", "Particulars", "Note No.", curCol, compCol);
            for (ReportingDtos.ScheduleIiiLineDto line : report.statementOfPnlLines()) {
                String indent = "  ".repeat(Math.max(0, line.indentLevel()));
                writeStyledRow(
                    pnlSheet,
                    p++,
                    line.isSubtotal() ? boldStyle : null,
                    nullToEmpty(line.lineCode()),
                    nullToEmpty(line.section()),
                    indent + nullToEmpty(line.particulars()),
                    nullToEmpty(line.noteNo()),
                    nullToEmpty(line.currentAmount()),
                    nullToEmpty(line.comparativeAmount())
                );
            }
            autoSizeColumns(pnlSheet, 6);

            // Sheet 3: Notes to Accounts
            Sheet notesSheet = wb.createSheet("Notes to Accounts");
            int n = 0;
            writeStyledRow(notesSheet, n++, boldStyle, safeCompany + " — Notes to Financial Statements");
            writeStyledRow(notesSheet, n++, null, "As at: " + report.asOfDate(), "Rounding Scale: " + report.roundingScale());
            n++;
            writeStyledRow(notesSheet, n++, headerStyle, "Note No.", "Line Code", "Note Title", "Entity Type", "Particulars", curCol, compCol);
            for (ReportingDtos.ScheduleIiiNoteDto note : report.notes()) {
                writeStyledRow(
                    notesSheet,
                    n++,
                    boldStyle,
                    nullToEmpty(note.noteNo()),
                    nullToEmpty(note.lineCode()),
                    nullToEmpty(note.title()),
                    "NOTE_HEADER",
                    "Note " + nullToEmpty(note.noteNo()) + " — " + nullToEmpty(note.title()),
                    nullToEmpty(note.currentTotal()),
                    nullToEmpty(note.comparativeTotal())
                );
                if (note.items() != null) {
                    for (ReportingDtos.ScheduleIiiNoteItemDto item : note.items()) {
                        writeStyledRow(
                            notesSheet,
                            n++,
                            null,
                            nullToEmpty(note.noteNo()),
                            nullToEmpty(note.lineCode()),
                            nullToEmpty(note.title()),
                            nullToEmpty(item.entityType()),
                            "  " + nullToEmpty(item.name()),
                            nullToEmpty(item.currentAmount()),
                            nullToEmpty(item.comparativeAmount())
                        );
                    }
                }
            }
            autoSizeColumns(notesSheet, 7);

            // Sheet 4: Unmapped Ledgers
            Sheet unmappedSheet = wb.createSheet("Unmapped Ledgers");
            int u = 0;
            writeStyledRow(unmappedSheet, u++, boldStyle, safeCompany + " — Schedule III Unmapped Ledger Warnings");
            u++;
            writeStyledRow(unmappedSheet, u++, headerStyle, "Ledger ID", "Ledger Name", "Account Group", "Nature",
                "Fallback Schedule III Line", "Closing Amount", "Side");
            if (report.unmappedLedgers() == null || report.unmappedLedgers().isEmpty()) {
                writeStyledRow(unmappedSheet, u, null, "", "All active Balance Sheet ledgers are explicitly mapped.", "", "", "", "0.00", "");
            } else {
                for (ReportingDtos.ScheduleIiiUnmappedLedgerDto ul : report.unmappedLedgers()) {
                    writeStyledRow(
                        unmappedSheet,
                        u++,
                        null,
                        ul.ledgerId() != null ? ul.ledgerId().toString() : "",
                        nullToEmpty(ul.ledgerName()),
                        nullToEmpty(ul.groupName()),
                        nullToEmpty(ul.nature()),
                        nullToEmpty(ul.fallbackLineCode()),
                        nullToEmpty(ul.closingAmount()),
                        nullToEmpty(ul.closingSide())
                    );
                }
            }
            autoSizeColumns(unmappedSheet, 7);

            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new MoneyCraftException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "MC-RPT-EXCEL-EXPORT-ERROR",
                "Schedule III Excel Export Failed",
                "Failed to write Schedule III Excel workbook: " + ex.getMessage()
            );
        }
    }

    private static void writeStyledRow(Sheet sheet, int rowIndex, CellStyle style, String... values) {
        Row row = sheet.createRow(rowIndex);
        for (int i = 0; i < values.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(values[i] != null ? values[i] : "");
            if (style != null) {
                cell.setCellStyle(style);
            }
        }
    }

    private static void autoSizeColumns(Sheet sheet, int count) {
        for (int i = 0; i < count; i++) {
            sheet.setColumnWidth(i, i == 2 || i == 4 ? 9500 : 5200);
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
