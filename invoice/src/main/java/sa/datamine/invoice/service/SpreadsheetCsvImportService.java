package sa.datamine.invoice.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.SpreadsheetRepository;

/**
 * Imports the four useful columns of the customer receipts CSV:
 * Date, Amount, DESCRIPTION and REFERENCE.
 */
@Service
@RequiredArgsConstructor
public class SpreadsheetCsvImportService {

    private static final int DEFAULT_CURRENCY_ID = 2;
    private static final DateTimeFormatter CSV_DATE_FORMAT = DateTimeFormatter.ofPattern("M/d/uuuu");
    private static final DateTimeFormatter SHORT_CSV_DATE_FORMAT = DateTimeFormatter.ofPattern("M/d/uu");

    private final SpreadsheetRepository spreadsheetRepository;
    private final CurrencyRepository currencyRepository;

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
                .replace('\u00A0', ' ')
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

    public Spreadsheet transformRow(String row) {
        return transformRow(parseCsvRow(row), defaultCurrency());
    }

    @Transactional
    public List<Spreadsheet> loadCsv(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("A non-empty CSV file is required");
        }

        Currency currency = defaultCurrency();
        List<Spreadsheet> payments = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (header == null || parseCsvRow(header).size() < 4) {
                throw new IllegalArgumentException("CSV header must contain Date, Amount, DESCRIPTION and REFERENCE");
            }

            String row;
            int lineNumber = 1;
            while ((row = reader.readLine()) != null) {
                lineNumber++;
                if (row.isBlank() || parseCsvRow(row).get(0).isBlank()) {
                    continue;
                }
                try {
                    payments.add(transformRow(parseCsvRow(row), currency));
                } catch (IllegalArgumentException exception) {
                    throw new IllegalArgumentException("Invalid CSV row " + lineNumber + ": "
                            + exception.getMessage(), exception);
                }
            }
        }

        return spreadsheetRepository.saveAll(payments);
    }

    public Spreadsheet transformRow(List<String> columns) {
        return transformRow(columns, defaultCurrency());
    }

    private Spreadsheet transformRow(List<String> columns, Currency currency) {
        if (columns.size() < 4) {
            throw new IllegalArgumentException("expected at least four columns");
        }

        Spreadsheet payment = new Spreadsheet();
        payment.setDateAdd(transformDate(columns.get(0)));
        BigDecimal amount = transformAmount(columns.get(1));
        payment.setInvoiceAmount(amount);
        payment.setReceivedAmount(amount);
        payment.setDescription(columns.get(2));
        String reference = columns.get(3).trim();
        payment.setInvoiceId(reference.isEmpty() ? UUID.randomUUID().toString() : reference);
        payment.setInvoiceCurrency(currency);
        payment.setReceivedCurrency(currency);
        return payment;
    }

    private Currency defaultCurrency() {
        return currencyRepository.findById(DEFAULT_CURRENCY_ID)
                .orElseThrow(() -> new NoSuchElementException("Default currency 2 not found"));
    }

    @Transactional
    public List<Spreadsheet> loadExcel(MultipartFile file) throws IOException, org.apache.poi.openxml4j.exceptions.InvalidFormatException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("A non-empty Excel file is required");
        }

        Currency currency = defaultCurrency();
        List<Spreadsheet> payments = new ArrayList<>();
        DataFormatter formatter = new DataFormatter();

        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {
            for (int sheetIndex = 1; sheetIndex < workbook.getNumberOfSheets(); sheetIndex++) {
                Sheet sheet = workbook.getSheetAt(sheetIndex);
                for (Row row : sheet) {
                    Cell dateCell = row.getCell(0);
                    String date = cellValue(dateCell, formatter);
                    if (date.isBlank() || date.equalsIgnoreCase("date")) {
                        continue;
                    }

                    List<String> columns = List.of(
                            date,
                            cellValue(row.getCell(1), formatter),
                            cellValue(row.getCell(2), formatter),
                            cellValue(row.getCell(3), formatter));
                    try {
                        payments.add(transformRow(columns, currency));
                    } catch (IllegalArgumentException exception) {
                        throw new IllegalArgumentException("Invalid Excel row " + (row.getRowNum() + 1)
                                + " in sheet " + sheet.getSheetName() + ": "
                                + exception.getMessage(), exception);
                    }
                }
            }
        }

        return spreadsheetRepository.saveAll(payments);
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
