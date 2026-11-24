package sa.datamine.invoice.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.PaymentGroupDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.GpInvoice;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.repository.GpInvoiceRepository;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;
import sa.datamine.invoice.repository.PaymentRepository;

/**
 * The Excel report of the payments dated in a period, in three sheets.
 * <ul>
 * <li>Payments: a payment alone is one line, its GP invoices go on the lines below (its own cells stay empty there).
 * Payments linked together are a block: a colored line for the group (client, invoice total, status, comment), then
 * one line per payment, the GP invoices of the group beside them, and an empty line.</li>
 * <li>No invoice amount: the payments of the period that have none, with the amount received.</li>
 * <li>GP not linked: every GP invoice that is not linked to any payment, since the beginning (not limited to the
 * period).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PaymentReportService {

    private record Column(String title, int width) {
    }

    private static final int RECEIVED_COLUMN = 10;
    private static final int NET_COLUMN = 12;
    private static final int STATUS_COLUMN = 14;

    private static final List<Column> PAYMENT_COLUMNS = List.of(new Column("Description", 44),
            new Column("Journal entry", 14), new Column("Date", 12),
            new Column("Client", 24), new Column("Country", 18), new Column("Invoice amount", 16),
            new Column("Currency", 10), new Column("Gp Id", 14), new Column("Gp amount", 14),
            new Column("Currency", 10), new Column("Amount received", 16), new Column("Currency", 10),
            new Column("Net amount", 16), new Column("Currency", 10), new Column("STATUS", 22),
            new Column("Comment", 60));
    private static final List<Column> WITHOUT_INVOICE_COLUMNS = List.of(new Column("Description", 44),
            new Column("Journal entry", 14),
            new Column("Date", 12), new Column("Client", 24), new Column("Country", 18),
            new Column("Amount received", 16), new Column("Currency", 10));
    private static final List<Column> UNLINKED_GP_COLUMNS = List.of(new Column("Gp Id", 16),
            new Column("Gp amount", 16), new Column("Currency", 10), new Column("Invoice date", 14),
            new Column("STATUS", 24));

    private static final byte[] INK = {0x31, 0x30, 0x30};
    private static final byte[] BACKGROUND = {(byte) 0xF3, (byte) 0xF3, (byte) 0xF3};
    private static final byte[] ACCENT = {0x60, (byte) 0x8B, (byte) 0xA6};
    private static final byte[] ACCENT_TINT = {(byte) 0xDC, (byte) 0xE7, (byte) 0xEE};

    private final PaymentRepository paymentRepository;
    private final PaymentDetailsRepository detailsRepository;
    private final PaymentHistoryRepository historyRepository;
    private final GpInvoiceRepository gpInvoiceRepository;

    /** The workbook (.xlsx) of the payments dated from the first to the last day, both included. */
    public byte[] build(LocalDate from, LocalDate to) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        List<Payment> payments = paymentRepository.findForReport(start, end);
        Map<Integer, List<PaymentDetails>> links = detailsRepository.findForReport(start, end).stream()
                .collect(Collectors.groupingBy(link -> link.getPayment().getIdPayment()));
        Map<Integer, String> statuses = historyRepository.findLatestForReport(start, end).stream()
                .collect(Collectors.toMap(history -> history.getPayment().getIdPayment(),
                        history -> history.getPaymentStatus().getCode()));

        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles styles = new Styles(book);
            writePayments(book.createSheet("Payments"), styles, groups(payments), links, statuses);
            writeWithoutInvoice(book.createSheet("No invoice amount"), styles, payments.stream()
                    .filter(payment -> payment.getInvoiceAmount() == null && !payment.getDatePayment().isBefore(start)
                            && payment.getDatePayment().isBefore(end))
                    .sorted((a, b) -> b.getDatePayment().compareTo(a.getDatePayment())).toList());
            writeUnlinkedGps(book.createSheet("GP not linked"), styles, gpInvoiceRepository.findNotLinked());
            book.write(out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new BusinessException("Report not created: the file could not be written. Try again.", exception);
        }
    }

    /** A block per payment alone or per group of linked payments, newest first (as the payment list). */
    private static List<PaymentGroupDto> groups(List<Payment> payments) {
        Map<Integer, List<Payment>> byRow = payments.stream().collect(Collectors.groupingBy(
                payment -> payment.getIdLink() == null ? payment.getIdPayment() : -payment.getIdLink(),
                LinkedHashMap::new, Collectors.toList()));
        List<PaymentGroupDto> groups = new ArrayList<>(byRow.entrySet().stream()
                .map(row -> new PaymentGroupDto(row.getKey() < 0 ? -row.getKey() : null, row.getValue())).toList());
        Collections.reverse(groups);
        return groups;
    }

    // ---------- Sheet 1: the payments and their GP invoices

    private static void writePayments(Sheet sheet, Styles styles, List<PaymentGroupDto> groups,
                                      Map<Integer, List<PaymentDetails>> links, Map<Integer, String> statuses) {
        writeHeader(sheet, styles, PAYMENT_COLUMNS);
        int next = 1;
        for (PaymentGroupDto group : groups) {
            List<PaymentDetails> gps = group.getPayments().stream()
                    .flatMap(payment -> links.getOrDefault(payment.getIdPayment(), List.of()).stream()).toList();
            String status = statuses.getOrDefault(group.getCarrier().getIdPayment(),
                    PaymentMatchingService.NOT_MATCHED);
            next = writeGroup(sheet, styles, next, group, gps, status);
        }
    }

    /**
     * The lines of a payment alone or of a group of linked payments; returns the index of the next free line.
     * A linked group starts with its line (totals, status, final net amount). Then its payments and GP invoices, one
     * per line, by date (a payment before a GP invoice of the same day), each with the net amount so far in its
     * currency: a payment adds its amount received, a GP invoice takes its amount off (payment 500 -> 500,
     * GP 300 -> 200). A payment alone carries the client, totals, status and comment on its own line.
     */
    private static int writeGroup(Sheet sheet, Styles styles, int first, PaymentGroupDto group,
                                  List<PaymentDetails> gps, String status) {
        List<Payment> payments = group.getPayments();
        String comment = comment(group, gps, status);
        int next = first;
        if (group.isLinked()) {
            Row mother = sheet.createRow(next++);
            for (int column = 0; column < PAYMENT_COLUMNS.size(); column++) {
                cell(mother, column, styles.mother);
            }
            cell(mother, 0, styles.mother).setCellValue("The next " + payments.size() + " are linked");
            writeGroupCells(mother, styles.mother, styles.motherMoney, group, status, comment);
            writeNet(mother, styles.mother, styles.motherMoney, net(payments, gps));
        }
        boolean severalClients = group.getClients().size() > 1;
        Map<String, BigDecimal> running = new java.util.TreeMap<>();
        for (Object entry : byDate(payments, gps)) {
            Row row = sheet.createRow(next++);
            if (entry instanceof Payment payment) {
                writeDescription(row, styles.text, payment);
                cell(row, 2, styles.date).setCellValue(payment.getDatePayment().toLocalDate());
                if (group.isLinked()) {
                    if (severalClients && payment.getClient() != null) {
                        // Clients linked together: each payment names its own client.
                        cell(row, 3, styles.text).setCellValue(payment.getClient().getName());
                        writeCountry(row, styles.text, payment.getClient());
                    }
                    amount(row, 5, payment.getInvoiceAmount(), styles.money);
                    amount(row, RECEIVED_COLUMN, payment.getReceivedAmount(), styles.money);
                    cell(row, RECEIVED_COLUMN + 1, styles.text).setCellValue(payment.getReceivedCurrency().getCode());
                } else {
                    writeGroupCells(row, styles.text, styles.money, group, status, comment);
                }
                String code = payment.getReceivedCurrency().getCode();
                writeRunning(row, styles, code, running.merge(code, payment.getReceivedAmount(), BigDecimal::add));
            } else {
                PaymentDetails gp = (PaymentDetails) entry;
                cell(row, 2, styles.date).setCellValue(gpDate(gp));
                cell(row, 7, styles.text).setCellValue(gp.getGpId());
                amount(row, 8, gp.getAmount(), styles.money);
                String code = gp.getCurrency().getCode();
                cell(row, 9, styles.text).setCellValue(code);
                writeRunning(row, styles, code, running.merge(code, gp.getAmount().negate(), BigDecimal::add));
            }
        }
        return group.isLinked() ? next + 1 : next;
    }

    /** The payments and the GP invoices of a group by date: a payment first on the same day, then by id. */
    private static List<Object> byDate(List<Payment> payments, List<PaymentDetails> gps) {
        record Entry(Object value, LocalDate date, int kind, int id) {
        }
        List<Entry> entries = new ArrayList<>();
        payments.forEach(payment -> entries.add(new Entry(payment, payment.getDatePayment().toLocalDate(), 0,
                payment.getIdPayment())));
        gps.forEach(gp -> entries.add(new Entry(gp, gpDate(gp), 1, gp.getIdPaymentDetails())));
        entries.sort(java.util.Comparator.comparing(Entry::date).thenComparingInt(Entry::kind)
                .thenComparingInt(Entry::id));
        return entries.stream().map(Entry::value).toList();
    }

    /** The date of a GP invoice line: the date of the GP invoice, or the day it was linked when it has none. */
    private static LocalDate gpDate(PaymentDetails gp) {
        return gp.getGpInvoice().getDateInvoice() != null ? gp.getGpInvoice().getDateInvoice()
                : gp.getDateAdd().toLocalDate();
    }

    /** The net amount so far after a line, in its currency. */
    private static void writeRunning(Row row, Styles styles, String code, BigDecimal net) {
        amount(row, NET_COLUMN, net, styles.money);
        cell(row, NET_COLUMN + 1, styles.text).setCellValue(code);
    }

    /** The description without its journal entry, then the journal entry (left empty when it has none). */
    private static void writeDescription(Row row, CellStyle text, Payment payment) {
        cell(row, 0, text).setCellValue(payment.getDescriptionWithoutJournalEntry());
        if (payment.getJournalEntry() != null) {
            cell(row, 1, text).setCellValue(payment.getJournalEntry());
        }
    }

    /** The country of the client, left empty when the client has none. */
    private static void writeCountry(Row row, CellStyle text, Client client) {
        if (client.getCountry() != null) {
            cell(row, 4, text).setCellValue(client.getCountry().getName());
        }
    }

    /** Client, country, invoice amount and currency, status and comment: the cells of a payment alone or a group. */
    private static void writeGroupCells(Row row, CellStyle text, CellStyle money, PaymentGroupDto group,
                                        String status, String comment) {
        if (group.getClientNames() != null) {
            cell(row, 3, text).setCellValue(group.getClientNames());
            cell(row, 4, text).setCellValue(group.getCountryNames());
        }
        amount(row, 5, group.getInvoiceTotal(), money);
        if (group.getInvoiceCurrency() != null) {
            cell(row, 6, text).setCellValue(group.getInvoiceCurrency());
        }
        // Received in one currency: its total; in several: each total in the net amount below.
        if (!"Mixed".equals(group.getReceivedCurrency())) {
            amount(row, RECEIVED_COLUMN, group.getReceivedTotal(), money);
            cell(row, RECEIVED_COLUMN + 1, text).setCellValue(group.getReceivedCurrency());
        }
        cell(row, STATUS_COLUMN, text).setCellValue(status);
        if (comment != null) {
            cell(row, STATUS_COLUMN + 1, text).setCellValue(comment);
        }
    }

    /** The final net amount of a group: one currency gives a number; several a text, one amount per currency. */
    private static void writeNet(Row row, CellStyle text, CellStyle money, Map<String, BigDecimal> net) {
        if (net.size() == 1) {
            Map.Entry<String, BigDecimal> only = net.entrySet().iterator().next();
            amount(row, NET_COLUMN, only.getValue(), money);
            cell(row, NET_COLUMN + 1, text).setCellValue(only.getKey());
        } else {
            cell(row, NET_COLUMN, text).setCellValue(net.entrySet().stream()
                    .map(entry -> money(entry.getValue()) + " " + entry.getKey()).collect(Collectors.joining("; ")));
            cell(row, NET_COLUMN + 1, text).setCellValue("Mixed");
        }
    }

    /**
     * What the status means for the group: the amount not allocated (PARTIAL, NOT MATCHED with an invoice amount), or
     * the situation (a GP invoice not validated, GP invoices above the invoice amount, nothing to compare). Null
     * when COMPLETED.
     */
    private static String comment(PaymentGroupDto group, List<PaymentDetails> gps, String status) {
        BigDecimal gpTotal = gps.stream().map(PaymentDetails::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        String currency = group.getInvoiceCurrency() == null ? "" : " " + group.getInvoiceCurrency();
        return switch (status) {
            case PaymentMatchingService.PARTIAL ->
                    "Unallocated: " + money(group.getInvoiceTotal().subtract(gpTotal)) + currency;
            case PaymentMatchingService.NOT_RESOLVED -> "GP invoices exceed the invoice amount by "
                    + money(gpTotal.subtract(group.getInvoiceTotal())) + currency;
            case PaymentMatchingService.PENDING_GP_VALIDATION -> "GP invoices not validated: " + gps.stream()
                    .filter(gp -> !gp.getGpInvoice().isValidated()).map(PaymentDetails::getGpId)
                    .collect(Collectors.joining(", "));
            case PaymentMatchingService.NOT_MATCHED -> {
                if (group.getPayments().stream().anyMatch(payment -> payment.getInvoiceAmount() == null)) {
                    yield gps.isEmpty() ? "No invoice amount, no GP invoice" : "No invoice amount";
                }
                yield "Unallocated: " + money(group.getInvoiceTotal()) + currency + " (no GP invoice)";
            }
            default -> null;
        };
    }

    /**
     * The final net amount of a group, per currency: the amounts received minus the GP invoices linked (positive:
     * money not allocated yet; negative: more GP invoices than money received), as the lines of the group.
     */
    private static Map<String, BigDecimal> net(List<Payment> payments, List<PaymentDetails> gps) {
        Map<String, BigDecimal> net = new java.util.TreeMap<>();
        for (Payment payment : payments) {
            net.merge(payment.getReceivedCurrency().getCode(), payment.getReceivedAmount(), BigDecimal::add);
        }
        for (PaymentDetails gp : gps) {
            net.merge(gp.getCurrency().getCode(), gp.getAmount().negate(), BigDecimal::add);
        }
        return net;
    }

    private static String money(BigDecimal amount) {
        return String.format(Locale.US, "%,.2f", amount);
    }

    // ---------- Sheet 2: the payments without invoice amount

    private static void writeWithoutInvoice(Sheet sheet, Styles styles, List<Payment> payments) {
        writeHeader(sheet, styles, WITHOUT_INVOICE_COLUMNS);
        int next = 1;
        for (Payment payment : payments) {
            Row row = sheet.createRow(next++);
            writeDescription(row, styles.text, payment);
            cell(row, 2, styles.date).setCellValue(payment.getDatePayment().toLocalDate());
            if (payment.getClient() != null) {
                cell(row, 3, styles.text).setCellValue(payment.getClient().getName());
                writeCountry(row, styles.text, payment.getClient());
            }
            amount(row, 5, payment.getReceivedAmount(), styles.money);
            cell(row, 6, styles.text).setCellValue(payment.getReceivedCurrency().getCode());
        }
    }

    // ---------- Sheet 3: the GP invoices not linked to any payment

    private static void writeUnlinkedGps(Sheet sheet, Styles styles, List<GpInvoice> gpInvoices) {
        writeHeader(sheet, styles, UNLINKED_GP_COLUMNS);
        int next = 1;
        for (GpInvoice gp : gpInvoices) {
            Row row = sheet.createRow(next++);
            cell(row, 0, styles.text).setCellValue(gp.getReference());
            amount(row, 1, gp.getAmount(), styles.money);
            cell(row, 2, styles.text).setCellValue(gp.getCurrency().getCode());
            if (gp.getDateInvoice() != null) {
                cell(row, 3, styles.date).setCellValue(gp.getDateInvoice());
            }
            cell(row, 4, styles.text).setCellValue(gp.getStatus().getCode());
        }
    }

    // ---------- Cells

    private static void writeHeader(Sheet sheet, Styles styles, List<Column> columns) {
        Row row = sheet.createRow(0);
        for (int column = 0; column < columns.size(); column++) {
            cell(row, column, styles.header).setCellValue(columns.get(column).title());
            sheet.setColumnWidth(column, columns.get(column).width() * 256);
        }
        sheet.createFreezePane(0, 1);
    }

    private static void amount(Row row, int column, BigDecimal amount, CellStyle style) {
        if (amount != null) {
            cell(row, column, style).setCellValue(amount.doubleValue());
        }
    }

    /** The cell of the column (created when it is not there yet), with its style. */
    private static Cell cell(Row row, int column, CellStyle style) {
        Cell cell = row.getCell(column) != null ? row.getCell(column) : row.createCell(column);
        cell.setCellStyle(style);
        return cell;
    }

    /** The styles of the workbook, in the colors of the application. */
    private static final class Styles {
        final XSSFCellStyle header;
        final CellStyle text;
        final CellStyle date;
        final CellStyle money;
        final CellStyle mother;
        final CellStyle motherMoney;

        Styles(XSSFWorkbook book) {
            XSSFFont bold = book.createFont();
            bold.setBold(true);
            bold.setColor(new XSSFColor(INK, null));
            header = style(book, bold, BACKGROUND, null);
            header.setBorderBottom(BorderStyle.THIN);
            header.setBottomBorderColor(new XSSFColor(ACCENT, null));
            text = style(book, null, null, null);
            date = style(book, null, null, "yyyy-mm-dd");
            money = style(book, null, null, "#,##0.00");
            mother = style(book, bold, ACCENT_TINT, null);
            motherMoney = style(book, bold, ACCENT_TINT, "#,##0.00");
        }

        private static XSSFCellStyle style(XSSFWorkbook book, XSSFFont font, byte[] fill, String format) {
            XSSFCellStyle style = book.createCellStyle();
            if (font != null) {
                style.setFont(font);
            }
            if (fill != null) {
                style.setFillForegroundColor(new XSSFColor(fill, null));
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            if (format != null) {
                style.setDataFormat(book.createDataFormat().getFormat(format));
            }
            return style;
        }
    }
}
