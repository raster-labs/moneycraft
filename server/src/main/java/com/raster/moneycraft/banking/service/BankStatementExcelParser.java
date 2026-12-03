package com.raster.moneycraft.banking.service;

import com.raster.moneycraft.foundation.error.MoneyCraftException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;

/**
 * Safe Apache POI Excel (.xlsx / .xls) bank statement parser enforcing exact BigDecimal
 * arithmetic (zero float/double monetary fields, zero java.util.Date imports) and bounded
 * row/size limits for Auto-BRS statement imports (W7-SRV-001).
 */
public final class BankStatementExcelParser {

    public static final int MAX_WORKBOOK_BYTES = 16 * 1024 * 1024;
    public static final int MAX_STATEMENT_ROWS = 50_000;

    private static final List<DateTimeFormatter> FLEX_DATE_FORMATS = List.of(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("dd-MM-yyyy"),
        DateTimeFormatter.ofPattern("dd/MM/yyyy"),
        DateTimeFormatter.ofPattern("dd.MM.yyyy"),
        DateTimeFormatter.ofPattern("yyyyMMdd"),
        DateTimeFormatter.ofPattern("dd/MM/yy"),
        DateTimeFormatter.ofPattern("dd-MM-yy"),
        new DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("d-MMM-yy")
            .toFormatter(Locale.ENGLISH),
        new DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("d-MMM-yyyy")
            .toFormatter(Locale.ENGLISH),
        new DateTimeFormatterBuilder()
            .parseCaseInsensitive()
            .appendPattern("d MMM yyyy")
            .toFormatter(Locale.ENGLISH)
    );

    private BankStatementExcelParser() {
    }

    public static boolean isExcelWorkbookBytes(byte[] bytes) {
        return isZipMagic(bytes) || isOle2Magic(bytes);
    }

    public static List<ParsedExcelRow> parseWorkbook(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-BNK-STATEMENT-INVALID",
                "Empty Excel Bank Statement",
                "Uploaded Excel bank statement is empty."
            );
        }
        if (rawBytes.length > MAX_WORKBOOK_BYTES) {
            throw new MoneyCraftException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "MC-BNK-STATEMENT-TOO-LARGE",
                "Bank Statement Exceeds Size Limit",
                "Excel bank statement exceeds maximum 16 MiB size."
            );
        }

        try (Workbook wb = openWorkbook(rawBytes)) {
            if (wb.getNumberOfSheets() == 0) {
                throw new MoneyCraftException(
                    HttpStatus.BAD_REQUEST,
                    "MC-BNK-STATEMENT-INVALID",
                    "Empty Excel Workbook",
                    "Excel bank statement workbook contains no sheets."
                );
            }
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter formatter = new DataFormatter(Locale.ENGLISH, true);
            return extractRowsFromSheet(sheet, formatter);
        } catch (MoneyCraftException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MoneyCraftException(
                HttpStatus.BAD_REQUEST,
                "MC-BNK-STATEMENT-INVALID",
                "Malformed Excel Bank Statement",
                "Failed to parse Excel (.xlsx/.xls) bank statement workbook."
            );
        }
    }

    private static Workbook openWorkbook(byte[] rawBytes) throws IOException {
        if (isZipMagic(rawBytes)) {
            return new XSSFWorkbook(new ByteArrayInputStream(rawBytes));
        }
        if (isOle2Magic(rawBytes)) {
            return new HSSFWorkbook(new ByteArrayInputStream(rawBytes));
        }
        throw new MoneyCraftException(
            HttpStatus.BAD_REQUEST,
            "MC-BNK-STATEMENT-INVALID",
            "Invalid Excel Container",
            "Excel bank statement does not start with valid .xlsx (ZIP) or .xls (OLE2) magic bytes."
        );
    }

    private static List<ParsedExcelRow> extractRowsFromSheet(Sheet sheet, DataFormatter formatter) {
        int lastRow = Math.min(sheet.getLastRowNum(), MAX_STATEMENT_ROWS);
        int headerRowIdx = -1;
        int dateIdx = 0;
        int valueDateIdx = -1;
        int descIdx = 1;
        int instIdx = 2;
        int utrIdx = -1;
        int debitIdx = 3;
        int creditIdx = 4;
        int balIdx = 5;

        int maxHeaderScan = Math.min(lastRow, 20);
        for (int r = sheet.getFirstRowNum(); r <= maxHeaderScan; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            List<String> cells = readRowStrings(row, formatter);
            String joined = String.join(" ", cells).toLowerCase(Locale.ROOT);
            if (joined.contains("date")
                && (joined.contains("withdraw") || joined.contains("debit")
                    || joined.contains("deposit") || joined.contains("credit")
                    || joined.contains("amount"))) {
                headerRowIdx = r;
                instIdx = -1;
                dateIdx = -1;
                descIdx = -1;
                debitIdx = -1;
                creditIdx = -1;
                balIdx = -1;
                for (int c = 0; c < cells.size(); c++) {
                    String h = cells.get(c).trim().toLowerCase(Locale.ROOT);
                    if (h.contains("value") && h.contains("date")) {
                        valueDateIdx = c;
                    } else if (dateIdx < 0 && (h.equals("date") || h.contains("txn") || h.contains("date"))) {
                        dateIdx = c;
                    } else if (h.contains("desc") || h.contains("narr") || h.contains("particular")
                        || h.contains("remark")) {
                        descIdx = c;
                    } else if (h.contains("utr")) {
                        utrIdx = c;
                    } else if (h.contains("ref") || h.contains("chq") || h.contains("cheque")
                        || h.contains("inst")) {
                        instIdx = c;
                    } else if (h.contains("withdraw") || h.contains("debit") || h.equals("dr")) {
                        debitIdx = c;
                    } else if (h.contains("deposit") || h.contains("credit") || h.equals("cr")) {
                        creditIdx = c;
                    } else if (h.contains("bal")) {
                        balIdx = c;
                    }
                }
                if (dateIdx < 0) {
                    dateIdx = 0;
                }
                if (descIdx < 0) {
                    descIdx = 1;
                }
                if (debitIdx < 0) {
                    debitIdx = 3;
                }
                if (creditIdx < 0) {
                    creditIdx = 4;
                }
                break;
            }
        }

        int startRow = headerRowIdx >= 0 ? headerRowIdx + 1 : sheet.getFirstRowNum();
        List<ParsedExcelRow> out = new ArrayList<>();
        for (int r = startRow; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            LocalDate txnDate = readCellDate(row.getCell(dateIdx), formatter);
            if (txnDate == null) {
                continue;
            }
            LocalDate valDate = valueDateIdx >= 0 ? readCellDate(row.getCell(valueDateIdx), formatter) : null;
            if (valDate == null) {
                valDate = txnDate;
            }
            String desc = readCellString(row.getCell(descIdx), formatter);
            String inst = instIdx >= 0 ? readCellString(row.getCell(instIdx), formatter) : "";
            String utr = utrIdx >= 0 ? readCellString(row.getCell(utrIdx), formatter) : "";
            String instOut = !inst.isBlank() ? inst : utr;
            String utrOut = !utr.isBlank() ? utr : inst;

            BigDecimal withdrawal = readCellAmount(row.getCell(debitIdx), formatter, false);
            BigDecimal deposit = readCellAmount(row.getCell(creditIdx), formatter, false);
            if (withdrawal.signum() <= 0 && deposit.signum() <= 0) {
                continue;
            }
            BigDecimal runningBal = balIdx >= 0 ? readOptionalSignedAmount(row.getCell(balIdx), formatter) : null;
            out.add(new ParsedExcelRow(
                txnDate,
                valDate,
                instOut.isBlank() ? null : instOut,
                utrOut.isBlank() ? null : utrOut,
                desc,
                withdrawal,
                deposit,
                runningBal
            ));
        }
        return out;
    }

    private static List<String> readRowStrings(Row row, DataFormatter formatter) {
        short lastCell = row.getLastCellNum();
        int count = Math.max(0, Math.min(lastCell, 64));
        List<String> list = new ArrayList<>(count);
        for (int c = 0; c < count; c++) {
            list.add(readCellString(row.getCell(c), formatter));
        }
        return list;
    }

    private static String readCellString(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA
            ? cell.getCachedFormulaResultType()
            : cell.getCellType();
        if (type == CellType.BLANK || type == CellType.ERROR) {
            return "";
        }
        if (type == CellType.NUMERIC && !DateUtil.isCellDateFormatted(cell)) {
            if (cell instanceof XSSFCell xssf && xssf.getRawValue() != null) {
                String raw = xssf.getRawValue().trim();
                if (raw.endsWith(".0")) {
                    return raw.substring(0, raw.length() - 2);
                }
                return raw;
            }
        }
        String formatted = formatter.formatCellValue(cell);
        return formatted == null ? "" : formatted.trim();
    }

    private static LocalDate readCellDate(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType() == CellType.FORMULA
            ? cell.getCachedFormulaResultType()
            : cell.getCellType();
        if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate();
        }
        String raw = readCellString(cell, formatter);
        return tryParseDate(raw);
    }

    private static BigDecimal readCellAmount(Cell cell, DataFormatter formatter, boolean signed) {
        BigDecimal parsed = readOptionalSignedAmount(cell, formatter);
        if (parsed == null) {
            return BigDecimal.ZERO;
        }
        return signed ? parsed : parsed.abs();
    }

    private static BigDecimal readOptionalSignedAmount(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType() == CellType.FORMULA
            ? cell.getCachedFormulaResultType()
            : cell.getCellType();
        if (type == CellType.BLANK || type == CellType.ERROR) {
            return null;
        }
        if (type == CellType.NUMERIC && cell instanceof XSSFCell xssf && xssf.getRawValue() != null) {
            String rawVal = xssf.getRawValue().trim();
            if (!rawVal.isEmpty()) {
                try {
                    return new BigDecimal(rawVal);
                } catch (NumberFormatException ignored) {
                    // Fall through to formatted string parsing
                }
            }
        }
        String raw = formatter.formatCellValue(cell);
        return parseDecimalString(raw);
    }

    public static BigDecimal parseDecimalString(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String s = raw.replace(",", "").replace("\u20B9", "").replace("INR", "").trim();
        if (s.isEmpty() || "-".equals(s)) {
            return null;
        }
        boolean neg = false;
        String upper = s.toUpperCase(Locale.ROOT);
        if (upper.endsWith("DR")) {
            neg = true;
            s = s.substring(0, s.length() - 2).trim();
        } else if (upper.endsWith("CR")) {
            s = s.substring(0, s.length() - 2).trim();
        }
        if (s.startsWith("(") && s.endsWith(")") && s.length() > 2) {
            neg = true;
            s = s.substring(1, s.length() - 1).trim();
        }
        try {
            BigDecimal val = new BigDecimal(s);
            return neg ? val.abs().negate() : val;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static LocalDate tryParseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String clean = raw.trim();
        for (DateTimeFormatter fmt : FLEX_DATE_FORMATS) {
            try {
                return LocalDate.parse(clean, fmt);
            } catch (RuntimeException ignored) {
                // try next pattern
            }
        }
        return null;
    }

    private static boolean isZipMagic(byte[] b) {
        return b != null && b.length >= 4
            && b[0] == 0x50 && b[1] == 0x4B && b[2] == 0x03 && b[3] == 0x04;
    }

    private static boolean isOle2Magic(byte[] b) {
        return b != null && b.length >= 4
            && (b[0] & 0xFF) == 0xD0 && (b[1] & 0xFF) == 0xCF
            && (b[2] & 0xFF) == 0x11 && (b[3] & 0xFF) == 0xE0;
    }

    public record ParsedExcelRow(
        LocalDate txnDate,
        LocalDate valueDate,
        String instrumentNo,
        String utrReference,
        String description,
        BigDecimal withdrawalAmount,
        BigDecimal depositAmount,
        BigDecimal runningBalance
    ) {
    }
}
