package sa.datamine.invoice.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.PaymentFormDto;
import sa.datamine.invoice.dto.PaymentGroupDto;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentHistory;
import sa.datamine.invoice.entity.PaymentStatus;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.NotFoundException;
import sa.datamine.invoice.repository.ClientRepository;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;
import sa.datamine.invoice.repository.PaymentRepository;
import sa.datamine.invoice.repository.PaymentStatusRepository;

@Service
@RequiredArgsConstructor
@Transactional
public class PaymentService {

    /** Rows per page of the payment list. */
    public static final int LIST_PAGE_SIZE = 10;

    private final PaymentRepository paymentRepository;
    private final ClientRepository clientRepository;
    private final CurrencyRepository currencyRepository;
    private final PaymentDetailsRepository detailsRepository;
    private final PaymentHistoryRepository historyRepository;
    private final PaymentStatusRepository statusRepository;
    private final PaymentMatchingService matchingService;

    /**
     * One page of the payment list, filtered by the selected clients and countries (empty = all). A row is a payment
     * alone, or the payments linked together: shown when one of them matches the filters, with all of them.
     */
    @Transactional(readOnly = true)
    public Page<PaymentGroupDto> search(List<Integer> clientIds, List<Integer> countryIds, Integer currencyId,
                                        String statusCode, boolean withoutClient, boolean withoutInvoice,
                                        boolean linked, LocalDateTime dateFrom, LocalDateTime dateTo,
                                        int page) {
        boolean filterClients = clientIds != null && !clientIds.isEmpty();
        boolean filterCountries = countryIds != null && !countryIds.isEmpty();
        List<Integer> clients = filterClients ? clientIds : List.of(-1);
        List<Integer> countries = filterCountries ? countryIds : List.of(-1);
        String status = statusCode == null || statusCode.isBlank() ? null : statusCode;

        Page<Integer> keys = PageSupport.query(page, LIST_PAGE_SIZE, pageable -> paymentRepository.searchRowKeys(
                filterClients, clients, filterCountries, countries, currencyId,
                status, withoutClient, withoutInvoice, linked, dateFrom, dateTo, pageable));
        Map<Integer, List<Payment>> rows = keys.isEmpty() ? Map.of()
                : paymentRepository.findByRowKeys(keys.getContent()).stream().collect(Collectors.groupingBy(
                        payment -> payment.getIdLink() == null ? payment.getIdPayment() : -payment.getIdLink()));
        return keys.map(key -> new PaymentGroupDto(key < 0 ? -key : null, rows.get(key)));
    }

    public List<PaymentStatus> findStatuses() {
        return statusRepository.findAll();
    }

    public Payment findById(Integer id) {
        return paymentRepository.findWithRelationsByIdPayment(id)
                .orElseThrow(() ->
                        new NotFoundException("Payment"));
    }

    /** Current status (latest history entry) of each payment of a list page, in one query. */
    public Map<Integer, PaymentHistory> findLatestHistoryByPayment(List<Payment> payments) {
        if (payments.isEmpty()) {
            return Map.of();
        }
        return historyRepository.findLatestByPaymentIds(ids(payments)).stream()
                .collect(Collectors.toMap(history -> history.getPayment().getIdPayment(), Function.identity()));
    }

    private static List<Integer> ids(List<Payment> payments) {
        return payments.stream().map(Payment::getIdPayment).toList();
    }

    private static void checkNotNegative(BigDecimal amount, String name) {
        if (amount != null && amount.signum() < 0) {
            throw new BusinessException(name + " cannot be negative.");
        }
        checkDigits(amount, name);
    }

    /** An amount fits DECIMAL(18, 2): at most 16 digits before the point and 2 after (null is accepted). */
    static void checkDigits(BigDecimal amount, String name) {
        if (amount != null && (amount.scale() > 2 || amount.precision() - amount.scale() > 16)) {
            throw new BusinessException(name + " must have at most 16 digits and 2 decimals.");
        }
    }

    /** A text fits its column (null is accepted). */
    static void checkLength(String text, int max, String name) {
        if (text != null && text.length() > max) {
            throw new BusinessException(name + " cannot exceed " + max + " characters.");
        }
    }

    public Payment save(PaymentFormDto form, Integer userId) {
        boolean creating = form.getIdPayment() == null;
        if (form.getDatePayment() == null) {
            throw new BusinessException("Payment date is required.");
        }
        if (form.getReceivedAmount() == null || form.getReceivedCurrencyId() == null) {
            throw new BusinessException("Amount received and its currency are required.");
        }

        Payment payment = creating
                ? new Payment()
                : findById(form.getIdPayment());

        // A new payment needs its client; an existing one may still have none (imported payment).
        if (form.getClientId() == null && creating) {
            throw new BusinessException("Client is required.");
        }
        payment.setClient(form.getClientId() == null ? null : clientRepository.findById(form.getClientId())
            .orElseThrow(() -> new BusinessException("Client not found: choose a client in the list.")));
        // Invoice: any currency, optional, but amount and currency go together.
        if ((form.getInvoiceAmount() == null) != (form.getInvoiceCurrencyId() == null)) {
            throw new BusinessException("Invoice amount and its currency go together: fill both or leave both empty.");
        }
        payment.setInvoiceCurrency(form.getInvoiceCurrencyId() == null
            ? null
            : currencyRepository.findById(form.getInvoiceCurrencyId())
                .orElseThrow(() -> new BusinessException(
                        "Invoice currency not found: choose a currency in the list.")));
        payment.setReceivedCurrency(currencyRepository.findById(form.getReceivedCurrencyId())
                .orElseThrow(() -> new BusinessException(
                        "Currency received not found: choose a currency in the list.")));
        // The banks receive in USD or in ZAR only.
        if (!CurrencyService.RECEIVED_CODES.contains(payment.getReceivedCurrency().getCode().toUpperCase())) {
            throw new BusinessException("Currency received must be "
                    + String.join(" or ", CurrencyService.RECEIVED_CODES)
                    + ": the banks receive in these currencies only.");
        }
        checkNotNegative(form.getInvoiceAmount(), "Invoice amount");
        checkNotNegative(form.getReceivedAmount(), "Amount received");
        checkNotNegative(form.getWhtAmount(), "WHT");
        if (form.getDescription() == null || form.getDescription().isBlank()) {
            throw new BusinessException("Description is required.");
        }
        payment.setDescription(form.getDescription().trim());
        checkLength(payment.getDescription(), 500, "Description");
        payment.setInvoiceAmount(form.getInvoiceAmount());
        payment.setReceivedAmount(form.getReceivedAmount());
        payment.setWhtAmount(form.getWhtAmount());
        // The screens give a day: an existing payment keeps its time when its day does not change.
        LocalDateTime current = payment.getDatePayment();
        payment.setDatePayment(current != null && current.toLocalDate().equals(form.getDatePayment())
            ? current : form.getDatePayment().atStartOfDay());
        if (payment.getIdLink() != null) {
            // The payments linked together have one client, or clients linked together: the others never change.
            PaymentGroupDto group = new PaymentGroupDto(payment.getIdLink(),
                    paymentRepository.findByIdLinkOrderByDatePaymentAscIdPaymentAsc(payment.getIdLink()));
            if (!group.isClientsCompatible()) {
                throw new BusinessException("Payment not saved: its client is not linked with the clients of the "
                        + "payments linked with it (" + group.getClientNames() + "). "
                        + "Choose a linked client, or unlink the payment first.");
            }
        }

        Payment savedPayment = paymentRepository.save(payment);

        // New payment: no GP link yet, so NOT MATCHED. Edit: the invoice amount may change the group status.
        Integer id = savedPayment.getIdPayment();
        matchingService.recordHistory(matchingService.loadGroup(id).getPaymentIds(), id, null, false,
                form.getNote(), userId);
        return savedPayment;
    }

    /** A payment linked to others is not deleted: it is unlinked first, in its view. */
    public void delete(Integer id) {
        Payment payment = findById(id);
        if (payment.getIdLink() != null) {
            throw new BusinessException("Payment " + payment.getLabel()
                    + " cannot be deleted: it is linked to other payments. Unlink it in its view first.");
        }
        historyRepository.deleteByPayment_IdPayment(id);
        detailsRepository.deleteByPayment_IdPayment(id);
        paymentRepository.delete(payment);
    }
}
