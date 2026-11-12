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
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;
import sa.datamine.invoice.repository.PaymentRepository;

/**
 * The Excel report of the payments dated in a period. A payment alone is one line, its GP invoices go on the lines
 * below (its own cells stay empty there). Payments linked together are a block: a colored line for the group (client,
 * invoice total, status), then one line per payment, the GP invoices of the group beside them, and an empty line.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PaymentReportService {

    private static final String[] HEADERS = {"Description", "Date", "Client", "Country", "Invoice amount", "Currency",
            "Gp Id", "Gp amount", "Currency", "STATUS"};
    private static final int[] WIDTHS = {44, 12, 24, 18, 16, 10, 14, 14, 10, 20};

    private static final byte[] INK = {0x31, 0x30, 0x30};
    private static final byte[] BACKGROUND = {(byte) 0xF3, (byte) 0xF3, (byte) 0xF3};
    private static final byte[] ACCENT = {0x60, (byte) 0x8B, (byte) 0xA6};
    private static final byte[] ACCENT_TINT = {(byte) 0xDC, (byte) 0xE7, (byte) 0xEE};

    private final PaymentRepository paymentRepository;
    private final PaymentDetailsRepository detailsRepository;
    private final PaymentHistoryRepository historyRepository;

    /** The workbook (.xlsx) of the payments dated from the first to the last day, both included. */
    public byte[] build(LocalDate from, LocalDate to) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();
        List<PaymentGroupDto> groups = groups(paymentRepository.findForReport(start, end));
        Map<Integer, List<PaymentDetails>> links = detailsRepository.findForReport(start, end).stream()
                .collect(Collectors.groupingBy(link -> link.getPayment().getIdPayment()));
        Map<Integer, String> statuses = historyRepository.findLatestForReport(start, end).stream()
                .collect(Collectors.toMap(history -> history.getPayment().getIdPayment(),
                        history -> history.getPaymentStatus().getCode()));

        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles styles = new Styles(book);
            Sheet sheet = book.createSheet("Payments");
            writeHeader(sheet, styles);
            int next = 1;
            for (PaymentGroupDto group : groups) {
                List<PaymentDetails> gps = group.getPayments().stream()
                        .flatMap(payment -> links.getOrDefault(payment.getIdPayment(), List.of()).stream()).toList();
                String status = statuses.getOrDefault(group.getCarrier().getIdPayment(),
                        PaymentMatchingService.NOT_MATCHED);
                next = writeGroup(sheet, styles, next, group, gps, status);
            }
            sheet.createFreezePane(0, 1);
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

    private static void writeHeader(Sheet sheet, Styles styles) {
        Row row = sheet.createRow(0);
        for (int column = 0; column < HEADERS.length; column++) {
            cell(row, column, styles.header).setCellValue(HEADERS[column]);
            sheet.setColumnWidth(column, WIDTHS[column] * 256);
        }
    }

    /** The lines of a payment alone or of a group of linked payments; returns the index of the next free line. */
    private static int writeGroup(Sheet sheet, Styles styles, int first, PaymentGroupDto group,
                                  List<PaymentDetails> gps, String status) {
        List<Payment> payments = group.getPayments();
        int next = first;
        if (group.isLinked()) {
            Row mother = sheet.createRow(next++);
            for (int column = 0; column < HEADERS.length; column++) {
                cell(mother, column, styles.mother);
            }
            cell(mother, 0, styles.mother).setCellValue("The next " + payments.size() + " are linked");
            writeGroupCells(mother, styles.mother, styles.motherMoney, group, status);
        }
        for (int line = 0; line < Math.max(payments.size(), gps.size()); line++) {
            Row row = sheet.createRow(next++);
            if (line < payments.size()) {
                Payment payment = payments.get(line);
                cell(row, 0, styles.text).setCellValue(payment.getDescription());
                cell(row, 1, styles.date).setCellValue(payment.getDatePayment().toLocalDate());
                if (group.isLinked()) {
                    amount(row, 4, payment.getInvoiceAmount(), styles.money);
                } else {
                    writeGroupCells(row, styles.text, styles.money, group, status);
                }
            }
            if (line < gps.size()) {
                PaymentDetails gp = gps.get(line);
                cell(row, 6, styles.text).setCellValue(gp.getGpId());
                amount(row, 7, gp.getAmount(), styles.money);
                cell(row, 8, styles.text).setCellValue(gp.getCurrency().getCode());
            }
        }
        return group.isLinked() ? next + 1 : next;
    }

    /** Client, country, invoice amount and currency, status: the cells of a payment alone or of a group. */
    private static void writeGroupCells(Row row, CellStyle text, CellStyle money, PaymentGroupDto group,
                                        String status) {
        Client client = group.getClient();
        if (client != null) {
            cell(row, 2, text).setCellValue(client.getName());
            cell(row, 3, text).setCellValue(client.getCountry().getName());
        }
        amount(row, 4, group.getInvoiceTotal(), money);
        if (group.getInvoiceCurrency() != null) {
            cell(row, 5, text).setCellValue(group.getInvoiceCurrency());
        }
        cell(row, 9, text).setCellValue(status);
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
