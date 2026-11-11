package sa.datamine.invoice.service;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.PaymentImportDto;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.PaymentRepository;

/**
 * Imports payments from a CSV or Excel file of customer receipts. Two layouts are recognised from the header:
 * <ul>
 *   <li>standard: Date, Amount, DESCRIPTION, REFERENCE (in ZAR);</li>
 *   <li>HSBC: Credit Amount, Debit Amount, Post Date, Narrative (in USD; rows without credit are ignored).</li>
 * </ul>
 * {@link #preview} reads the file without saving anything; {@link #importFile} reads it the same way and saves.
 * The imported payments have no client until one is selected.
 */
@Service
@RequiredArgsConstructor
public class PaymentCsvImportService {

    private static final int STANDARD_CURRENCY_ID = 2;
    private static final int HSBC_CURRENCY_ID = 1;
    private static final DateTimeFormatter CSV_DATE_FORMAT = DateTimeFormatter.ofPattern("M/d/uuuu");
    private static final DateTimeFormatter SHORT_CSV_DATE_FORMAT = DateTimeFormatter.ofPattern("M/d/uu");
    private static final DateTimeFormatter HSBC_DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    /** Column names of the two layouts, shown in the preview of an Excel file. */
    private static final List<String> STANDARD_HEADERS = List.of("Date", "Amount", "DESCRIPTION", "REFERENCE");
    private static final List<String> HSBC_HEADERS = List.of("Credit Amount", "Debit Amount", "Post Date", "Narrative");

    private final PaymentRepository paymentRepository;
    private final CurrencyRepository currencyRepository;

    /** Reads a CSV (.csv) or Excel (.xls, .xlsx) file and returns the payments it gives, without saving them. */
    public PaymentImportDto preview(String fileName, byte[] content) throws IOException {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("Choose a non-empty CSV or Excel file");
        }
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (name.endsWith(".csv")) {
            return parseCsv(fileName, content);
        }
        if (name.endsWith(".xlsx") || name.endsWith(".xls")) {
            return parseExcel(fileName, content);
        }
        throw new IllegalArgumentException("Only .csv, .xls and .xlsx files can be imported");
    }

    /** Reads the file exactly like the preview, then saves every payment it gives (all or nothing). */
    @Transactional
    public PaymentImportDto importFile(String fileName, byte[] content) throws IOException {
        PaymentImportDto result = preview(fileName, content);
        paymentRepository.saveAll(result.getPayments());
        return result;
    }

    public LocalDateTime transformDate(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("CSV date is required");
        }
        try {
            return LocalDate.parse(value.trim(), CSV_DATE_FORMAT).atStartOfDay();
        } catch (DateTimeParseException exception) {
            try {
                return LocalDate.parse(value.trim(), SHORT_CSV_DATE_FORMAT).atStartOfDay();
            } catch (DateTimeParseException shortFormatException) {
                throw new IllegalArgumentException("Invalid CSV date: " + value, exception);
            }
        }
    }

    public BigDecimal transformAmount(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("CSV amount is required");
        }
        String normalized = value.trim()
                .replace(' ', ' ')
                .replaceAll("\\s+", "")
                .replaceAll("^[\\[\\(]+|[\\]\\)]+$", "");
        int comma = normalized.lastIndexOf(',');
        int dot = normalized.lastIndexOf('.');
        if (comma >= 0 && dot >= 0) {
            if (comma > dot) {
                normalized = normalized.replace(".", "").replace(',', '.');
            } else {
                normalized = normalized.replace(",", "");
            }
        } else if (comma >= 0) {
            normalized = normalized.replace(',', '.');
        }
        try {
            if (!normalized.matches("[+-]?\\d+(\\.\\d+)?")) {
                throw new NumberFormatException("unsupported amount format");
            }
            return new BigDecimal(normalized);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid CSV amount: " + value, exception);
        }
    }

    public Payment transformRow(String row) {
        return transformRow(parseCsvRow(row), currency(STANDARD_CURRENCY_ID));
    }

    public Payment transformRow(List<String> columns) {
        return transformRow(columns, currency(STANDARD_CURRENCY_ID));
    }

    private PaymentImportDto parseCsv(String fileName, byte[] content) throws IOException {
        List<Payment> payments = new ArrayList<>();
        List<List<String>> rows = new ArrayList<>();
        Set<Integer> ignored = new LinkedHashSet<>();
        List<String> headers;
        boolean hsbc;

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new ByteArrayInputStream(content), StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (header == null || parseCsvRow(header).size() < 4) {
                throw new IllegalArgumentException("CSV header must contain Date, Amount, DESCRIPTION and REFERENCE");
            }
            headers = firstFour(parseCsvRow(header.replace("﻿", "")));
            hsbc = isHsbcHeader(parseCsvRow(header));
            Currency currency = currency(hsbc ? HSBC_CURRENCY_ID : STANDARD_CURRENCY_ID);

            String row;
            int lineNumber = 1;
            while ((row = reader.readLine()) != null) {
                lineNumber++;
                if (row.isBlank()) {
                    continue;
                }
                List<String> columns = parseCsvRow(row);
                rows.add(firstFour(columns));
                int dateIndex = hsbc ? 2 : 0;
                if (columns.size() <= dateIndex || columns.get(dateIndex).isBlank()
                        || (hsbc && (columns.size() <= 0 || columns.get(0).isBlank()))) {
                    ignored.add(rows.size() - 1);
                    continue;
                }
                try {
                    payments.add(hsbc ? transformHsbcRow(columns, currency) : transformRow(columns, currency));
                } catch (IllegalArgumentException exception) {
                    throw new IllegalArgumentException("Invalid CSV row " + lineNumber + ": "
                            + exception.getMessage(), exception);
                }
            }
        }
        return new PaymentImportDto(fileName, hsbc ? "HSBC CSV" : "Standard CSV", headers, rows, ignored,
                payments);
    }

    private PaymentImportDto parseExcel(String fileName, byte[] content) throws IOException {
        List<Payment> payments = new ArrayList<>();
        List<List<String>> rows = new ArrayList<>();
        Set<Integer> ignored = new LinkedHashSet<>();
        boolean hsbc;
        DataFormatter formatter = new DataFormatter();

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(content))) {
            hsbc = workbook.getNumberOfSheets() == 1
                    && isHsbcHeader(excelHeader(workbook.getSheetAt(0), formatter));
            Currency currency = currency(hsbc ? HSBC_CURRENCY_ID : STANDARD_CURRENCY_ID);
            int firstSheet = hsbc ? 0 : 1;
            for (int sheetIndex = firstSheet; sheetIndex < workbook.getNumberOfSheets(); sheetIndex++) {
                Sheet sheet = workbook.getSheetAt(sheetIndex);
                for (Row row : sheet) {
                    int dateIndex = hsbc ? 2 : 0;
                    Cell dateCell = row.getCell(dateIndex);
                    String date = dateCellValue(dateCell, formatter, hsbc);
                    if (date.equalsIgnoreCase("date") || date.equalsIgnoreCase("post date") || isEmpty(row, formatter)) {
                        continue;
                    }

                    List<String> columns = hsbc
                            ? List.of(cellValue(row.getCell(0), formatter),
                                    cellValue(row.getCell(1), formatter), date,
                                    cellValue(row.getCell(3), formatter))
                            : List.of(date, cellValue(row.getCell(1), formatter),
                                    cellValue(row.getCell(2), formatter),
                                    cellValue(row.getCell(3), formatter));
                    rows.add(columns);
                    if (date.isBlank() || (hsbc && cellValue(row.getCell(0), formatter).isBlank())) {
                        ignored.add(rows.size() - 1);
                        continue;
                    }
                    try {
                        payments.add(hsbc ? transformHsbcRow(columns, currency) : transformRow(columns, currency));
                    } catch (IllegalArgumentException exception) {
                        throw new IllegalArgumentException("Invalid Excel row " + (row.getRowNum() + 1)
                                + " in sheet " + sheet.getSheetName() + ": "
                                + exception.getMessage(), exception);
                    }
                }
            }
        }
        return new PaymentImportDto(fileName, hsbc ? "HSBC Excel" : "Standard Excel",
                hsbc ? HSBC_HEADERS : STANDARD_HEADERS, rows, ignored, payments);
    }

    /** The first four values of a row (missing ones are empty): the columns the import reads. */
    private static List<String> firstFour(List<String> columns) {
        List<String> values = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            values.add(index < columns.size() ? columns.get(index).trim() : "");
        }
        return values;
    }

    private Payment transformRow(List<String> columns, Currency currency) {
        if (columns.size() < 4) {
            throw new IllegalArgumentException("expected at least four columns");
        }

        Payment payment = new Payment();
        payment.setDatePayment(transformDate(columns.get(0)));
        BigDecimal amount = transformAmount(columns.get(1));
        // Like the client, the invoice amount and currency stay empty until entered with Edit payment.
        payment.setInvoiceAmount(null);
        payment.setInvoiceCurrency(null);
        payment.setReceivedAmount(amount);
        payment.setReceivedCurrency(currency);
        // The REFERENCE column is appended to the description: "DESCRIPTION - REFERENCE".
        String description = columns.get(2).trim();
        String reference = columns.get(3).trim();
        String text = reference.isEmpty() ? description
                : description.isEmpty() ? reference : description + " - " + reference;
        payment.setDescription(text.isEmpty() ? null : text.length() > 500 ? text.substring(0, 500) : text);
        return payment;
    }

    private Payment transformHsbcRow(List<String> columns, Currency currency) {
        if (columns.size() < 4) {
            throw new IllegalArgumentException("expected at least four columns");
        }

        Payment payment = new Payment();
        payment.setDatePayment(transformHsbcDate(columns.get(2)));
        BigDecimal amount = transformAmount(columns.get(0));
        // Like the client, the invoice amount and currency stay empty until entered with Edit payment.
        payment.setInvoiceAmount(null);
        payment.setInvoiceCurrency(null);
        payment.setReceivedAmount(amount);
        payment.setReceivedCurrency(currency);
        payment.setDescription(columns.get(3));
        return payment;
    }

    private LocalDateTime transformHsbcDate(String value) {
        try {
            return LocalDate.parse(value.trim(), HSBC_DATE_FORMAT).atStartOfDay();
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Invalid HSBC date: " + value, exception);
        }
    }

    private Currency currency(int id) {
        return currencyRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Currency " + id + " not found"));
    }

    private boolean isHsbcHeader(List<String> headers) {
        if (headers.size() < 4) {
            return false;
        }
        return normalize(headers.get(0)).equals("creditamount")
                && normalize(headers.get(1)).equals("debitamount")
                && normalize(headers.get(2)).equals("postdate")
                && normalize(headers.get(3)).equals("narrative");
    }

    private String normalize(String value) {
        return value == null ? "" : value.replace("﻿", "")
                .replaceAll("\\s+", "")
                .toLowerCase(Locale.ROOT);
    }

    /** A row whose first four cells are all empty is not counted as read. */
    private boolean isEmpty(Row row, DataFormatter formatter) {
        for (int index = 0; index < 4; index++) {
            if (!cellValue(row.getCell(index), formatter).isBlank()) {
                return false;
            }
        }
        return true;
    }

    private List<String> excelHeader(Sheet sheet, DataFormatter formatter) {
        Row header = sheet.getRow(sheet.getFirstRowNum());
        if (header == null) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            values.add(cellValue(header.getCell(index), formatter));
        }
        return values;
    }

    private String cellValue(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return "";
        }
        CellType valueType = cell.getCellType() == CellType.FORMULA
                ? cell.getCachedFormulaResultType()
                : cell.getCellType();
        if (valueType == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate().format(CSV_DATE_FORMAT);
        }
        return formatter.formatCellValue(cell).trim();
    }

    private String dateCellValue(Cell cell, DataFormatter formatter, boolean hsbc) {
        if (cell != null && cell.getCellType() == CellType.NUMERIC
                && DateUtil.isCellDateFormatted(cell)) {
            DateTimeFormatter format = hsbc ? HSBC_DATE_FORMAT : CSV_DATE_FORMAT;
            return cell.getLocalDateTimeCellValue().toLocalDate().format(format);
        }
        return cellValue(cell, formatter);
    }

    private List<String> parseCsvRow(String row) {
        List<String> columns = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;

        for (int index = 0; index < row.length(); index++) {
            char character = row.charAt(index);
            if (character == '"') {
                if (quoted && index + 1 < row.length() && row.charAt(index + 1) == '"') {
                    value.append('"');
                    index++;
                } else {
                    quoted = !quoted;
                }
            } else if (character == ',' && !quoted) {
                columns.add(value.toString());
                value.setLength(0);
            } else {
                value.append(character);
            }
        }
        if (quoted) {
            throw new IllegalArgumentException("unterminated quoted value");
        }
        columns.add(value.toString());
        return columns;
    }
}
