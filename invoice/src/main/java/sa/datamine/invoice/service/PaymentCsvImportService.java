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
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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
import sa.datamine.invoice.dto.PaymentGroupDto;
import sa.datamine.invoice.dto.PaymentImportDto;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.GpInvoice;
import sa.datamine.invoice.entity.GpInvoiceStatus;
import sa.datamine.invoice.entity.GpInvoiceStatusHistory;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;
import sa.datamine.invoice.entity.PaymentHistory;
import sa.datamine.invoice.entity.PaymentStatus;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.repository.AppUserRepository;
import sa.datamine.invoice.repository.ClientRepository;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.GpInvoiceRepository;
import sa.datamine.invoice.repository.GpInvoiceStatusHistoryRepository;
import sa.datamine.invoice.repository.GpInvoiceStatusRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;
import sa.datamine.invoice.repository.PaymentRepository;
import sa.datamine.invoice.repository.PaymentStatusRepository;

/**
 * Imports payments from a CSV or Excel file of customer receipts. Two layouts are recognised from the header:
 * <ul>
 *   <li>standard: Date, Amount, DESCRIPTION, REFERENCE, received in ZAR (rows without a date are ignored);</li>
 *   <li>HSBC: Credit Amount, Debit Amount, Post Date, Narrative, received in USD (rows without a date or
 *       without a credit amount are ignored);</li>
 *   <li>unallocated (Excel export of the unallocated transactions), two kinds recognised by the headers of a
 *       sheet (the first sheet that has them; the other sheets are not read):
 *       ZAR (FNB): TRX Date, Journal Entry, Reference, Client Name, Originating Debit Amount, Finance Comments;
 *       USD: TRX Date, Journal Entry, Reference, Originating Master Name (the client name), Originating Debit
 *       Amount, Finance comment. Headers in any order; amounts in ZAR or in USD. A debit is money received from the
 *       bank and gives a payment: the description is "Reference - Journal Entry"; the client is the one with that
 *       exact name (none when no client, or several, have it). A credit (column Originating Credit Amount, optional)
 *       gives a GP invoice VALIDATED at once: GP ID = Journal Entry ("-2", "-3"... when several credits of the file
 *       share it, "NO JE date amount" without journal entry), amount = the credit, date = TRX Date; a credit whose GP
 *       ID is already in the database is skipped (already imported). In both cases the finance comment
 *       goes into the note of the first history row. Rows without a date, or with neither debit nor credit, are
 *       ignored. At import, the GP invoices (credits) of a client found by its name are linked to the payments
 *       (debits) of that client in the same file: its payments are linked together when there are several
 *       (PaymentLinkService), then each of its GP invoices is linked to the group (payment_details on the payment
 *       that carries the links).</li>
 * </ul>
 * A payment gets its date, its amount received with its currency, its description, and an invoice amount equal to
 * the amount received, in the same currency. The client (except in an unallocated file) and the WHT stay null until
 * entered with Edit payment.
 * Like a payment created with the form, an imported payment starts NOT MATCHED (first row of its history).
 * {@link #preview} reads the file without saving anything; {@link #importFile} reads it the same way and saves.
 */
@Service
@RequiredArgsConstructor
public class PaymentCsvImportService {

    private static final DateTimeFormatter STANDARD_DATE_FORMAT = DateTimeFormatter.ofPattern("M/d/uuuu");
    private static final DateTimeFormatter SHORT_STANDARD_DATE_FORMAT = DateTimeFormatter.ofPattern("M/d/uu");
    private static final DateTimeFormatter HSBC_DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/uuuu");

    /** Column names of the two layouts: the HSBC one recognises an HSBC file; both name the preview of an Excel file. */
    private static final List<String> STANDARD_HEADERS = List.of("Date", "Amount", "DESCRIPTION", "REFERENCE");
    private static final List<String> HSBC_HEADERS = List.of("Credit Amount", "Debit Amount", "Post Date", "Narrative");
    /**
     * The two unallocated layouts: their headers, always in this order (date, journal entry, reference, client name,
     * debit = the payment, finance comment), and the currency of their amounts. The ZAR one (FNB) is tried first.
     */
    private record UnallocatedLayout(String format, String currencyCode, List<String> headers) {
    }

    private static final List<UnallocatedLayout> UNALLOCATED_LAYOUTS = List.of(
            new UnallocatedLayout("Unallocated ZAR Excel", "ZAR", List.of("TRX Date", "Journal Entry", "Reference",
                    "Client Name", "Originating Debit Amount", "Finance Comments")),
            // "Finance comment" is required: it tells the Data sheet from its copies (Data (2), Detail1) that lack it.
            new UnallocatedLayout("Unallocated USD Excel", "USD", List.of("TRX Date", "Journal Entry", "Reference",
                    "Originating Master Name", "Originating Debit Amount", "Finance comment")));
    /** Optional column of an unallocated sheet: a row with a credit (and no debit) gives a GP invoice. */
    private static final String UNALLOCATED_GP_HEADER = "Originating Credit Amount";

    /** Length of the reference (GP ID) column of a GP invoice. */
    private static final int GP_REFERENCE_MAX = 50;

    /** Length of the description column. */
    private static final int DESCRIPTION_MAX = 500;

    private final PaymentRepository paymentRepository;
    private final CurrencyRepository currencyRepository;
    private final PaymentStatusRepository statusRepository;
    private final PaymentHistoryRepository historyRepository;
    private final AppUserRepository appUserRepository;
    private final ClientRepository clientRepository;
    private final GpInvoiceRepository gpInvoiceRepository;
    private final GpInvoiceStatusRepository gpInvoiceStatusRepository;
    private final GpInvoiceStatusHistoryRepository gpInvoiceHistoryRepository;
    private final PaymentDetailsRepository detailsRepository;
    private final PaymentLinkService linkService;
    private final PaymentMatchingService matchingService;

    /** Reads a CSV (.csv) or Excel (.xls, .xlsx) file and returns the payments it gives, without saving them. */
    public PaymentImportDto preview(String fileName, byte[] content) throws IOException {
        if (content == null || content.length == 0) {
            throw new BusinessException(
                    "The file cannot be imported: it is empty. Choose a CSV or Excel file that contains payments.");
        }
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        if (name.endsWith(".csv")) {
            return parseCsv(fileName, content);
        }
        if (name.endsWith(".xlsx") || name.endsWith(".xls")) {
            return parseExcel(fileName, content);
        }
        throw new BusinessException("The file cannot be imported: only .csv, .xls and .xlsx files are accepted.");
    }

    /**
     * Reads the file exactly like the preview, then saves every payment it gives with its first history row,
     * NOT MATCHED, and every GP invoice it gives (credits of an unallocated file) with its first history row,
     * VALIDATED (the import validates it at once); both written by the given user, with the finance comment of the row if any (all or nothing).
     */
    @Transactional
    public PaymentImportDto importFile(String fileName, byte[] content, Integer userId) throws IOException {
        PaymentImportDto result = preview(fileName, content);
        paymentRepository.saveAll(result.getPayments());

        PaymentStatus notMatched = statusRepository.findByCode(PaymentMatchingService.NOT_MATCHED)
                .orElseThrow(() -> new IllegalStateException("Payment status not found: " + PaymentMatchingService.NOT_MATCHED));
        AppUser user = appUserRepository.getReferenceById(userId);
        String note = "Imported from " + fileName;
        List<PaymentHistory> histories = new ArrayList<>();
        for (int index = 0; index < result.getPayments().size(); index++) {
            String comment = result.getComments().get(index);
            PaymentHistory history = new PaymentHistory();
            history.setPayment(result.getPayments().get(index));
            history.setPaymentStatus(notMatched);
            history.setUser(user);
            history.setNote(note(note, comment));
            histories.add(history);
        }
        historyRepository.saveAll(histories);

        if (!result.getGpInvoices().isEmpty()) {
            GpInvoiceStatus validated = gpInvoiceStatusRepository.findByCode(GpInvoiceStatus.VALIDATED)
                    .orElseThrow(() -> new IllegalStateException(
                            "GP invoice status not found: " + GpInvoiceStatus.VALIDATED));
            for (GpInvoice gpInvoice : result.getGpInvoices()) {
                gpInvoice.setStatus(validated);
            }
            gpInvoiceRepository.saveAll(result.getGpInvoices());
            List<GpInvoiceStatusHistory> gpHistories = new ArrayList<>();
            for (int index = 0; index < result.getGpInvoices().size(); index++) {
                GpInvoiceStatusHistory history = new GpInvoiceStatusHistory();
                history.setGpInvoice(result.getGpInvoices().get(index));
                history.setStatus(validated);
                history.setChangedBy(user);
                history.setNote(note(note, result.getGpComments().get(index)));
                gpHistories.add(history);
            }
            gpInvoiceHistoryRepository.saveAll(gpHistories);
            linkGpInvoices(result, note, userId);
        }
        return result;
    }

    /**
     * Links the GP invoices (credits) of each client to its payments (debits) of the file: its payments are linked
     * together when there are several (the payment link rules), then each of its GP invoices is linked to the group,
     * on the payment that carries the links, with a history entry like a GP invoice added in the payment view. A GP
     * invoice whose client is not found, or has no payment in the file, stays not linked.
     */
    private void linkGpInvoices(PaymentImportDto result, String note, Integer userId) {
        Map<Integer, List<Payment>> paymentsByClient = new LinkedHashMap<>();
        for (Payment payment : result.getPayments()) {
            if (payment.getClient() != null) {
                paymentsByClient.computeIfAbsent(payment.getClient().getIdClient(), key -> new ArrayList<>()).add(payment);
            }
        }
        Map<Integer, List<GpInvoice>> gpInvoicesByClient = new LinkedHashMap<>();
        for (int index = 0; index < result.getGpInvoices().size(); index++) {
            Client client = result.getGpClients().get(index);
            if (client != null && paymentsByClient.containsKey(client.getIdClient())) {
                gpInvoicesByClient.computeIfAbsent(client.getIdClient(), key -> new ArrayList<>())
                        .add(result.getGpInvoices().get(index));
            }
        }
        gpInvoicesByClient.forEach((clientId, gpInvoices) -> {
            List<Integer> paymentIds = paymentsByClient.get(clientId).stream().map(Payment::getIdPayment).toList();
            Payment carrier = paymentIds.size() > 1
                    ? linkService.link(paymentIds, userId).getCarrier()
                    : paymentsByClient.get(clientId).get(0);
            for (GpInvoice gpInvoice : gpInvoices) {
                PaymentDetails detail = new PaymentDetails();
                detail.setPayment(carrier);
                detail.setGpInvoice(gpInvoice);
                detailsRepository.save(detail);
                matchingService.recordHistory(paymentIds, carrier.getIdPayment(), detail, true,
                        "GP invoice " + gpInvoice.getReference() + " linked by the import (" + note + ")", userId);
            }
        });
    }

    /** "Imported from <file>", followed by the finance comment of the row when it has one. */
    private static String note(String imported, String comment) {
        return comment == null ? imported : imported + ". Finance comments: " + comment;
    }

    private PaymentImportDto parseCsv(String fileName, byte[] content) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new ByteArrayInputStream(content), StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            List<String> columns = header == null ? List.of()
                    : parseCsvRow(header.replace("\uFEFF", ""), "the first row");
            if (columns.size() < 4) {
                throw new BusinessException(
                        "The file cannot be imported: the first row must be the header, with at least four columns.");
            }
            List<String> headers = firstFour(columns);
            boolean hsbc = isHsbcHeader(headers);
            PaymentImportDto result = emptyResult(fileName, hsbc ? "HSBC CSV" : "Standard CSV", headers);
            Currency currency = currency(hsbc ? "USD" : "ZAR");

            String line;
            int lineNumber = 1;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                // An empty line is not counted as read.
                if (!line.isBlank()) {
                    String position = "CSV row " + lineNumber;
                    addRow(result, firstFour(parseCsvRow(line, position)), hsbc, currency, position);
                }
            }
            return result;
        }
    }

    private PaymentImportDto parseExcel(String fileName, byte[] content) throws IOException {
        DataFormatter formatter = new DataFormatter();
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(content))) {
            // Unallocated: the first sheet whose header has the columns of a layout (the other sheets are not read).
            for (Sheet sheet : workbook) {
                for (UnallocatedLayout layout : UNALLOCATED_LAYOUTS) {
                    int[] columns = columns(firstRow(sheet), formatter, layout.headers());
                    if (columns != null) {
                        return parseUnallocated(fileName, sheet, layout, columns, formatter);
                    }
                }
            }
            // HSBC: one sheet, recognised by its header. Standard: the first sheet is not read.
            boolean hsbc = workbook.getNumberOfSheets() == 1
                    && isHsbcHeader(cells(firstRow(workbook.getSheetAt(0)), formatter, HSBC_DATE_FORMAT));
            List<String> headers = hsbc ? HSBC_HEADERS : STANDARD_HEADERS;
            PaymentImportDto result = emptyResult(fileName, hsbc ? "HSBC Excel" : "Standard Excel", headers);
            Currency currency = currency(hsbc ? "USD" : "ZAR");
            DateTimeFormatter dateFormat = hsbc ? HSBC_DATE_FORMAT : STANDARD_DATE_FORMAT;
            int dateIndex = hsbc ? 2 : 0;

            for (int sheetIndex = hsbc ? 0 : 1; sheetIndex < workbook.getNumberOfSheets(); sheetIndex++) {
                Sheet sheet = workbook.getSheetAt(sheetIndex);
                for (Row row : sheet) {
                    List<String> values = cells(row, formatter, dateFormat);
                    // The header row of each sheet and the empty rows are not counted as read.
                    if (values.get(dateIndex).equalsIgnoreCase(headers.get(dateIndex)) || String.join("", values).isEmpty()) {
                        continue;
                    }
                    addRow(result, values, hsbc, currency,
                            "Excel row " + (row.getRowNum() + 1) + " in sheet " + sheet.getSheetName());
                }
            }
            return result;
        }
    }

    /** The rows of an unallocated sheet, its columns in the order of the headers of its layout. */
    private PaymentImportDto parseUnallocated(String fileName, Sheet sheet, UnallocatedLayout layout, int[] columns,
            DataFormatter formatter) {
        // The credit column (GP invoices) is optional: without it the credits are ignored.
        int[] gpColumn = columns(firstRow(sheet), formatter, List.of(UNALLOCATED_GP_HEADER));
        if (gpColumn != null) {
            columns = Arrays.copyOf(columns, columns.length + 1);
            columns[columns.length - 1] = gpColumn[0];
        }
        List<String> headers = new ArrayList<>(layout.headers());
        if (gpColumn != null) {
            headers.add(UNALLOCATED_GP_HEADER);
        }
        PaymentImportDto result = emptyResult(fileName, layout.format(), headers);
        Currency currency = currency(layout.currencyCode());
        Map<String, Client> clients = clientsByName();
        GpReferences references = new GpReferences(gpColumn == null ? Set.of()
                : new HashSet<>(gpInvoiceRepository.findAllReferencesLowerCase()));
        for (Row row : sheet) {
            if (row.getRowNum() == sheet.getFirstRowNum()) {
                continue;
            }
            List<String> values = new ArrayList<>();
            for (int column : columns) {
                Cell cell = row.getCell(column);
                values.add(cell == null ? "" : cellValue(cell, formatter, STANDARD_DATE_FORMAT));
            }
            // An empty row is not counted as read.
            if (String.join("", values).isEmpty()) {
                continue;
            }
            result.getRows().add(values);
            int index = result.getRows().size() - 1;
            String date = values.get(0);
            // Debit: money received from the bank (a payment). Credit: a GP invoice.
            String amount = values.get(4);
            String creditAmount = gpColumn == null ? "" : values.get(6);
            String comment = values.get(5).isEmpty() ? null : values.get(5);
            boolean debit = hasAmount(amount);
            if (date.isEmpty() || (!debit && !hasAmount(creditAmount))) {
                result.getIgnoredRows().add(index);
                continue;
            }
            String position = "Excel row " + (row.getRowNum() + 1) + " in sheet " + sheet.getSheetName();
            if (!debit) {
                addGpInvoice(result, values, creditAmount, comment, currency, references, index, position,
                        clients.get(normalize(values.get(3))));
                continue;
            }
            try {
                Payment payment = new Payment();
                payment.setDatePayment(parseStandardDate(date));
                payment.setReceivedAmount(parseAmount(amount));
                payment.setReceivedCurrency(currency);
                // The invoice amount is the amount received, in the same currency.
                payment.setInvoiceAmount(payment.getReceivedAmount());
                payment.setInvoiceCurrency(currency);
                payment.setDescription(description(values.get(2), values.get(1)));
                if (payment.getDescription() == null) {
                    throw new BusinessException("no reference and no journal entry");
                }
                payment.setClient(clients.get(normalize(values.get(3))));
                if (payment.getClient() == null) {
                    result.getClientNotFoundRows().add(index);
                }
                result.getPayments().add(payment);
                result.getComments().add(comment);
            } catch (BusinessException exception) {
                throw rowError(position, exception);
            }
        }
        markLinkedGpInvoices(result);
        return result;
    }

    /** The GP invoices (credits) that the import will link: their client is found and has a payment in the file. */
    private static void markLinkedGpInvoices(PaymentImportDto result) {
        Set<Integer> clientsWithPayment = new HashSet<>();
        result.getPayments().stream().filter(payment -> payment.getClient() != null)
                .forEach(payment -> clientsWithPayment.add(payment.getClient().getIdClient()));
        List<Integer> rows = new ArrayList<>(result.getGpInvoiceRows());
        for (int index = 0; index < rows.size(); index++) {
            Client client = result.getGpClients().get(index);
            if (client != null && clientsWithPayment.contains(client.getIdClient())) {
                result.getGpLinkedRows().add(rows.get(index));
            }
        }
    }

    /**
     * The GP IDs of the credits of a file. The GP ID is unique in the database, so a credit gets: its journal entry;
     * "journal entry-2", "-3"... for the next credits of the file with the same journal entry; "NO JE yyyy-MM-dd
     * amount" for a credit without journal entry (same suffix if several). The GP ID depends only on the file, so
     * importing it again gives the same GP IDs, and those already in the database are skipped (already imported).
     */
    private static final class GpReferences {

        private final Set<String> inDatabase;
        private final Set<String> inFile = new HashSet<>();
        private final Map<String, Integer> occurrences = new HashMap<>();

        GpReferences(Set<String> inDatabase) {
            this.inDatabase = inDatabase;
        }

        /** The GP ID of the next credit whose GP ID would be this base. */
        String next(String base) {
            String key = base.toLowerCase(Locale.ROOT);
            String reference;
            do {
                int occurrence = occurrences.merge(key, 1, Integer::sum);
                reference = occurrence == 1 ? base : base + "-" + occurrence;
            } while (!inFile.add(reference.toLowerCase(Locale.ROOT)));
            return reference;
        }

        boolean inDatabase(String reference) {
            return inDatabase.contains(reference.toLowerCase(Locale.ROOT));
        }
    }

    /**
     * A credit of an unallocated sheet: a GP invoice, its GP ID given by {@link GpReferences} (the journal entry in
     * most cases), its amount the credit and its date the TRX date. A GP ID already in the database is skipped, not
     * imported (the row was already imported).
     */
    private static void addGpInvoice(PaymentImportDto result, List<String> values, String creditAmount, String comment,
            Currency currency, GpReferences references, int index, String position, Client client) {
        try {
            GpInvoice gpInvoice = new GpInvoice();
            gpInvoice.setAmount(parseAmount(creditAmount));
            gpInvoice.setCurrency(currency);
            gpInvoice.setDateInvoice(parseStandardDate(values.get(0)).toLocalDate());
            String journalEntry = values.get(1);
            String reference = references.next(journalEntry.isEmpty()
                    ? "NO JE " + gpInvoice.getDateInvoice() + " " + gpInvoice.getAmount().toPlainString()
                    : journalEntry);
            if (reference.length() > GP_REFERENCE_MAX) {
                throw new BusinessException("a GP ID longer than " + GP_REFERENCE_MAX + " characters (" + reference
                        + "): shorten the journal entry");
            }
            gpInvoice.setReference(reference);
            if (!reference.equals(journalEntry)) {
                result.getGpGeneratedReferences().put(index, reference);
            }
            if (references.inDatabase(reference)) {
                result.getGpExistingRows().add(index);
                return;
            }
            result.getGpInvoiceRows().add(index);
            result.getGpInvoices().add(gpInvoice);
            result.getGpComments().add(comment);
            result.getGpClients().add(client);
        } catch (BusinessException exception) {
            throw rowError(position, exception);
        }
    }

    /** An amount is given: not empty, and not a zero written "- 0" or "-" by the accounting format. */
    private static boolean hasAmount(String amount) {
        return amount.matches(".*[1-9].*");
    }

    /**
     * The clients by name, whatever its case and its spaces; a name that several clients have is left out (the
     * payment gets no client rather than a wrong one).
     */
    private Map<String, Client> clientsByName() {
        Map<String, Client> clients = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (Client client : clientRepository.findAll()) {
            String key = normalize(client.getName());
            clients.put(key, client);
            counts.merge(key, 1, Integer::sum);
        }
        counts.forEach((key, count) -> {
            if (count > 1) {
                clients.remove(key);
            }
        });
        return clients;
    }

    /** Position of each of the headers in this header row; null when one is missing. */
    private static int[] columns(Row header, DataFormatter formatter, List<String> headers) {
        if (header == null) {
            return null;
        }
        Map<String, Integer> found = new HashMap<>();
        for (Cell cell : header) {
            found.putIfAbsent(normalize(formatter.formatCellValue(cell)), cell.getColumnIndex());
        }
        int[] columns = new int[headers.size()];
        for (int index = 0; index < columns.length; index++) {
            Integer column = found.get(normalize(headers.get(index)));
            if (column == null) {
                return null;
            }
            columns[index] = column;
        }
        return columns;
    }

    private static PaymentImportDto emptyResult(String fileName, String format, List<String> headers) {
        return new PaymentImportDto(fileName, format, headers, new ArrayList<>(), new LinkedHashSet<>(),
                new LinkedHashSet<>(), new ArrayList<>(), new ArrayList<>(),
                new LinkedHashSet<>(), new LinkedHashSet<>(), new ArrayList<>(), new ArrayList<>(),
                new ArrayList<>(), new LinkedHashSet<>(), new HashMap<>());
    }

    /**
     * Keeps a row of the file for the preview (its four values, as read), then ignores it (no date, or no credit
     * amount in an HSBC file) or turns it into a payment. An invalid date or amount stops the import.
     */
    private void addRow(PaymentImportDto result, List<String> values, boolean hsbc, Currency currency, String position) {
        result.getRows().add(values);
        String date = values.get(hsbc ? 2 : 0);
        String amount = values.get(hsbc ? 0 : 1);
        if (date.isEmpty() || (hsbc && amount.isEmpty())) {
            result.getIgnoredRows().add(result.getRows().size() - 1);
            return;
        }
        try {
            Payment payment = new Payment();
            payment.setDatePayment(hsbc ? parseDate(date, HSBC_DATE_FORMAT) : parseStandardDate(date));
            payment.setReceivedAmount(parseAmount(amount));
            payment.setReceivedCurrency(currency);
            // The invoice amount is the amount received, in the same currency.
            payment.setInvoiceAmount(payment.getReceivedAmount());
            payment.setInvoiceCurrency(currency);
            // Standard: "DESCRIPTION - REFERENCE". HSBC: the narrative.
            payment.setDescription(hsbc ? description(values.get(3)) : description(values.get(2), values.get(3)));
            if (payment.getDescription() == null) {
                throw new BusinessException(hsbc ? "no narrative" : "no description and no reference");
            }
            result.getPayments().add(payment);
            result.getComments().add(null);
        } catch (BusinessException exception) {
            throw rowError(position, exception);
        }
    }

    /** A row that stops the import: where it is, what is wrong ("has an invalid amount (x)") and what to do. */
    private static BusinessException rowError(String position, BusinessException cause) {
        return new BusinessException("The file cannot be imported: " + position + " has " + cause.getMessage()
                + ". Fix the file and import it again.", cause);
    }

    /** The currency received of the layout: USD for an HSBC file, ZAR for a standard or an unallocated file. */
    private Currency currency(String code) {
        return currencyRepository.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("Currency " + code + " not found"));
    }

    /** M/d/yyyy, or M/d/yy. */
    private static LocalDateTime parseStandardDate(String value) {
        try {
            return parseDate(value, STANDARD_DATE_FORMAT);
        } catch (BusinessException exception) {
            return parseDate(value, SHORT_STANDARD_DATE_FORMAT);
        }
    }

    private static LocalDateTime parseDate(String value, DateTimeFormatter format) {
        try {
            return LocalDate.parse(value, format).atStartOfDay();
        } catch (DateTimeParseException exception) {
            throw new BusinessException("an invalid date (" + value + ")", exception);
        }
    }

    /**
     * 1250.50, 1,250.50 or 1.250,50 (the last separator is the decimal one), spaces and brackets allowed.
     * A negative amount is refused, like in the payment form.
     */
    private static BigDecimal parseAmount(String value) {
        if (value.isEmpty()) {
            throw new BusinessException("no amount");
        }
        String normalized = value.replace('\u00A0', ' ')
                .replaceAll("\\s+", "")
                .replaceAll("^[\\[(]+|[\\])]+$", "");
        int comma = normalized.lastIndexOf(',');
        int dot = normalized.lastIndexOf('.');
        if (comma >= 0 && dot >= 0) {
            normalized = comma > dot ? normalized.replace(".", "").replace(',', '.') : normalized.replace(",", "");
        } else if (comma >= 0) {
            normalized = normalized.replace(',', '.');
        }
        if (!normalized.matches("[+-]?\\d+(\\.\\d+)?")) {
            throw new BusinessException("an invalid amount (" + value + ")");
        }
        BigDecimal amount = new BigDecimal(normalized);
        if (amount.signum() < 0) {
            throw new BusinessException("a negative amount (" + value + ")");
        }
        return amount;
    }

    /** The non-empty texts joined by " - ", cut to the size of the column; null when there is no text. */
    private static String description(String... texts) {
        String text = Arrays.stream(texts).filter(part -> !part.isEmpty()).collect(Collectors.joining(" - "));
        return text.isEmpty() ? null : text.substring(0, Math.min(text.length(), DESCRIPTION_MAX));
    }

    private static boolean isHsbcHeader(List<String> headers) {
        return headers.stream().map(PaymentCsvImportService::normalize).toList()
                .equals(HSBC_HEADERS.stream().map(PaymentCsvImportService::normalize).toList());
    }

    /** A header or a client name compared whatever its case and its spaces. */
    private static String normalize(String header) {
        return header.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    /** The first four values of a CSV row, trimmed (missing ones are empty): the columns the import reads. */
    private static List<String> firstFour(List<String> columns) {
        List<String> values = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            values.add(index < columns.size() ? columns.get(index).trim() : "");
        }
        return values;
    }

    private static Row firstRow(Sheet sheet) {
        return sheet.getRow(sheet.getFirstRowNum());
    }

    /** The first four cells of an Excel row as text (empty when missing); a date cell is written in the given format. */
    private static List<String> cells(Row row, DataFormatter formatter, DateTimeFormatter dateFormat) {
        List<String> values = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            Cell cell = row == null ? null : row.getCell(index);
            values.add(cell == null ? "" : cellValue(cell, formatter, dateFormat));
        }
        return values;
    }

    private static String cellValue(Cell cell, DataFormatter formatter, DateTimeFormatter dateFormat) {
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate().format(dateFormat);
        }
        return formatter.formatCellValue(cell).trim();
    }

    /** Values of a CSV row: comma-separated, a value between double quotes may contain commas and "" for a quote. */
    private static List<String> parseCsvRow(String row, String position) {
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
            throw rowError(position, new BusinessException("a quoted value that is never closed"));
        }
        columns.add(value.toString());
        return columns;
    }
}
