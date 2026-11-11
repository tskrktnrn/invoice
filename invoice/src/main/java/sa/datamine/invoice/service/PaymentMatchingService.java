package sa.datamine.invoice.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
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
import sa.datamine.invoice.repository.AppUserRepository;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;
import sa.datamine.invoice.repository.PaymentRepository;
import sa.datamine.invoice.repository.PaymentStatusRepository;

/**
 * Computes matching groups (bank payments <-> GP invoices, many-to-many) and their status,
 * and writes the payment history. The status is always recalculated, never edited by hand.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PaymentMatchingService {

    public static final String NOT_MATCHED = "NOT MATCHED";
    /** At least one linked GP invoice is not validated yet: it wins over the comparison of the amounts. */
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

    /** Follows payment -> GP id -> payment links until no new detail is found. */
    public PaymentMatchingDto loadGroup(Integer idPayment) {
        Set<Integer> paymentIds = new HashSet<>(List.of(idPayment));
        Set<String> gpIds = new HashSet<>();
        Map<Integer, PaymentDetails> details = new LinkedHashMap<>();

        boolean grown = true;
        while (grown) {
            grown = false;
            List<PaymentDetails> found = new ArrayList<>(
                    detailsRepository.findByPayment_IdPaymentIn(paymentIds));
            if (!gpIds.isEmpty()) {
                found.addAll(detailsRepository.findByGpInvoice_ReferenceIn(gpIds));
            }
            for (PaymentDetails detail : found) {
                if (details.putIfAbsent(detail.getIdPaymentDetails(), detail) == null) {
                    grown = true;
                    paymentIds.add(detail.getPayment().getIdPayment());
                    gpIds.add(detail.getGpId());
                }
            }
        }

        List<Payment> payments = paymentRepository.findAllById(paymentIds).stream()
                .sorted(Comparator.comparing(Payment::getDatePayment).thenComparing(Payment::getIdPayment))
                .toList();
        List<PaymentDetails> sortedDetails = details.values().stream()
                .sorted(Comparator.comparing(PaymentDetails::getDateAdd)
                        .thenComparing(PaymentDetails::getIdPaymentDetails))
                .toList();

        return summarize(payments, sortedDetails, gpAmounts(sortedDetails));
    }

    /** Builds the totals and the status of a group. */
    private PaymentMatchingDto summarize(List<Payment> payments, List<PaymentDetails> details,
            Map<String, BigDecimal> gpAmounts) {
        BigDecimal receivedTotal = payments.stream()
                .map(Payment::getReceivedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal gpTotal = gpAmounts.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        String code;
        if (gpAmounts.isEmpty()) {
            code = NOT_MATCHED;
        } else if (details.stream().anyMatch(detail -> !detail.getGpInvoice().isValidated())) {
            code = PENDING_GP_VALIDATION;
        } else {
            int comparison = gpTotal.compareTo(receivedTotal);
            code = comparison < 0 ? PARTIAL : comparison == 0 ? COMPLETED : NOT_RESOLVED;
        }

        return new PaymentMatchingDto(payments, details, gpAmounts, receivedTotal, gpTotal,
                findStatus(code));
    }

    private static Map<String, BigDecimal> gpAmounts(Collection<PaymentDetails> details) {
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        for (PaymentDetails detail : details) {
            amounts.putIfAbsent(detail.getGpId(), detail.getAmount());
        }
        return amounts;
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
     * Recalculates the status of the given payments (each within its own group) and writes history:
     * the concerned payment gets an entry when it has a note, a created detail or a status change;
     * the other payments only when their status changes.
     *
     * @param paymentIds payments that may be affected (group before and after the change)
     * @param concernedId    payment the user acted on, or null
     * @param detail         detail attached to the concerned entry, or null
     * @param detailCreated  true when the action created the detail
     */
    public void recordHistory(Collection<Integer> paymentIds, Integer concernedId, PaymentDetails detail,
            boolean detailCreated, String note, Integer userId) {
        Set<Integer> ids = new LinkedHashSet<>();
        if (concernedId != null) {
            ids.add(concernedId);
        }
        ids.addAll(paymentIds);

        String trimmedNote = note == null || note.isBlank() ? null : note.trim();
        Map<Integer, PaymentMatchingDto> groups = new HashMap<>();

        for (Integer id : ids) {
            PaymentMatchingDto group = groups.get(id);
            if (group == null) {
                group = loadGroup(id);
                for (Integer member : group.getPaymentIds()) {
                    groups.put(member, group);
                }
            }

            String latestCode = historyRepository
                    .findFirstByPayment_IdPaymentOrderByDateAddDescIdPaymentHistoryDesc(id)
                    .map(history -> history.getPaymentStatus().getCode())
                    .orElse(null);
            boolean statusChanged = !group.getStatus().getCode().equals(latestCode);
            boolean concerned = id.equals(concernedId);

            if (!statusChanged && !(concerned && (trimmedNote != null || detailCreated))) {
                continue;
            }

            PaymentHistory history = new PaymentHistory();
            history.setPayment(paymentRepository.getReferenceById(id));
            history.setPaymentStatus(group.getStatus());
            history.setUser(appUserRepository.getReferenceById(userId));
            history.setPaymentDetails(concerned ? detail : null);
            history.setNote(concerned ? trimmedNote : LINKED_CHANGE_NOTE);
            historyRepository.save(history);
        }
    }
}
