package sa.datamine.invoice.service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.PaymentMatchingDto;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;
import sa.datamine.invoice.entity.PaymentHistory;
import sa.datamine.invoice.entity.PaymentStatus;
import sa.datamine.invoice.exception.NotFoundException;
import sa.datamine.invoice.repository.AppUserRepository;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;
import sa.datamine.invoice.repository.PaymentRepository;
import sa.datamine.invoice.repository.PaymentStatusRepository;

/**
 * Computes the matching group of a payment and its status, and writes the payment history.
 * A group is a payment alone, or the payments linked together (same id_link); its GP invoice links are carried by
 * its oldest payment. Every payment of a group shares the status of the group, always recalculated, never edited.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PaymentMatchingService {

    public static final String NOT_MATCHED = "NOT MATCHED";
    /**
     * At least one linked GP invoice is not validated yet: it wins over the comparison of the amounts (but not over
     * a missing invoice amount, which keeps the payment NOT MATCHED).
     */
    public static final String PENDING_GP_VALIDATION = "PENDING GP VALIDATION";
    public static final String NOT_RESOLVED = "NOT RESOLVED";
    public static final String PARTIAL = "PARTIAL";
    public static final String COMPLETED = "COMPLETED";

    /** Rows per page of the GP links and history tables of the payment view. */
    public static final int TABLE_PAGE_SIZE = 5;

    private static final String LINKED_CHANGE_NOTE = "Status recalculated after a change on a linked payment";

    private final PaymentRepository paymentRepository;
    private final PaymentDetailsRepository detailsRepository;
    private final PaymentHistoryRepository historyRepository;
    private final PaymentStatusRepository statusRepository;
    private final AppUserRepository appUserRepository;

    /** The payment and the payments linked with it, with the GP invoice links of the group. */
    public PaymentMatchingDto loadGroup(Integer idPayment) {
        Payment payment = paymentRepository.findById(idPayment)
                .orElseThrow(() -> new NotFoundException("Payment"));
        List<Payment> payments = payment.getIdLink() == null ? List.of(payment)
                : paymentRepository.findByIdLinkOrderByDatePaymentAscIdPaymentAsc(payment.getIdLink());
        List<PaymentDetails> details = detailsRepository
                .findByPayment_IdPaymentIn(payments.stream().map(Payment::getIdPayment).toList()).stream()
                .sorted(Comparator.comparing(PaymentDetails::getDateAdd).thenComparing(PaymentDetails::getIdPaymentDetails))
                .toList();
        return summarize(payments, details);
    }

    /**
     * Totals and status of the given payments with the given GP invoice links; also used to show the status
     * a group will have before it is linked.
     */
    public PaymentMatchingDto summarize(List<Payment> payments, List<PaymentDetails> details) {
        // The GP invoices settle the invoice amounts: every payment of the group needs one to be matched.
        BigDecimal invoiceTotal = payments.stream().anyMatch(payment -> payment.getInvoiceAmount() == null) ? null
                : payments.stream().map(Payment::getInvoiceAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, BigDecimal> gpAmounts = new LinkedHashMap<>();
        for (PaymentDetails detail : details) {
            gpAmounts.putIfAbsent(detail.getGpId(), detail.getAmount());
        }
        BigDecimal gpTotal = gpAmounts.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        String code;
        if (gpAmounts.isEmpty() || invoiceTotal == null) {
            code = NOT_MATCHED;
        } else if (details.stream().anyMatch(detail -> !detail.getGpInvoice().isValidated())) {
            code = PENDING_GP_VALIDATION;
        } else {
            int comparison = gpTotal.compareTo(invoiceTotal);
            code = comparison < 0 ? PARTIAL : comparison == 0 ? COMPLETED : NOT_RESOLVED;
        }

        return new PaymentMatchingDto(payments, details, gpAmounts, invoiceTotal, gpTotal, findStatus(code));
    }

    private PaymentStatus findStatus(String code) {
        return statusRepository.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("Payment status not found: " + code));
    }

    /** One page of the history of a payment, newest first. */
    @Transactional(readOnly = true)
    public Page<PaymentHistory> findHistoryPage(Integer idPayment, int page) {
        return PageSupport.query(page, TABLE_PAGE_SIZE,
                pageable -> historyRepository
                        .findByPayment_IdPaymentOrderByDateAddDescIdPaymentHistoryDesc(
                                idPayment, pageable));
    }

    /** One page of the GP invoice links of a matching group. */
    public Page<PaymentDetails> findLinksPage(PaymentMatchingDto group, int page) {
        return PageSupport.of(group.getDetails(), page, TABLE_PAGE_SIZE);
    }

    /**
     * Recalculates the status of the given payments and of every payment linked with them, and writes history:
     * the concerned payment gets an entry when it has a note, a created detail or a status change;
     * the other payments only when their status changes.
     *
     * @param paymentIds    payments that may be affected
     * @param concernedId   payment the user acted on, or null
     * @param detail        detail attached to the concerned entry, or null
     * @param detailCreated true when the action created the detail
     */
    public void recordHistory(Collection<Integer> paymentIds, Integer concernedId, PaymentDetails detail,
            boolean detailCreated, String note, Integer userId) {
        Set<Integer> ids = new LinkedHashSet<>();
        if (concernedId != null) {
            ids.add(concernedId);
        }
        ids.addAll(paymentIds);
        Map<Integer, PaymentMatchingDto> groups = loadGroups(ids);

        String trimmedNote = note == null || note.isBlank() ? null : note.trim();
        Map<Integer, String> currentCodes = new HashMap<>();
        for (PaymentHistory latest : historyRepository.findLatestByPaymentIds(groups.keySet())) {
            currentCodes.put(latest.getPayment().getIdPayment(), latest.getPaymentStatus().getCode());
        }
        for (Map.Entry<Integer, PaymentMatchingDto> entry : groups.entrySet()) {
            Integer id = entry.getKey();
            PaymentStatus status = entry.getValue().getStatus();
            boolean statusChanged = !status.getCode().equals(currentCodes.get(id));
            boolean concerned = id.equals(concernedId);
            if (statusChanged || (concerned && (trimmedNote != null || detailCreated))) {
                save(id, status, concerned ? detail : null, concerned ? trimmedNote : LINKED_CHANGE_NOTE, userId);
            }
        }
    }

    /** One history entry for each of the given payments, with the status of its group and the note (link, unlink). */
    public void writeHistory(Collection<Integer> paymentIds, String note, Integer userId) {
        Map<Integer, PaymentMatchingDto> groups = loadGroups(paymentIds);
        for (Integer id : paymentIds) {
            save(id, groups.get(id).getStatus(), null, note, userId);
        }
    }

    /** The group of each payment, and of each payment linked with them (a group is loaded once). */
    private Map<Integer, PaymentMatchingDto> loadGroups(Collection<Integer> paymentIds) {
        Map<Integer, PaymentMatchingDto> groups = new LinkedHashMap<>();
        for (Integer id : paymentIds) {
            if (!groups.containsKey(id)) {
                PaymentMatchingDto group = loadGroup(id);
                groups.put(id, group);
                for (Integer member : group.getPaymentIds()) {
                    groups.putIfAbsent(member, group);
                }
            }
        }
        return groups;
    }

    private void save(Integer idPayment, PaymentStatus status, PaymentDetails detail, String note, Integer userId) {
        PaymentHistory history = new PaymentHistory();
        history.setPayment(paymentRepository.getReferenceById(idPayment));
        history.setPaymentStatus(status);
        history.setUser(appUserRepository.getReferenceById(userId));
        history.setPaymentDetails(detail);
        history.setNote(note);
        historyRepository.save(history);
    }
}
