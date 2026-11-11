package sa.datamine.invoice.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.GpInvoiceFormDto;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.GpInvoice;
import sa.datamine.invoice.entity.GpInvoiceStatus;
import sa.datamine.invoice.entity.GpInvoiceStatusHistory;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.NotFoundException;
import sa.datamine.invoice.repository.AppUserRepository;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.GpInvoiceRepository;
import sa.datamine.invoice.repository.GpInvoiceStatusHistoryRepository;
import sa.datamine.invoice.repository.GpInvoiceStatusRepository;
import sa.datamine.invoice.repository.PaymentDetailsRepository;

/**
 * CRUD of the GP invoices.
 * <ul>
 *   <li>A new GP invoice is always PENDING VALIDATION; only an administrator validates it (no way back).</li>
 *   <li>Changing a VALIDATED GP invoice sends it back to PENDING VALIDATION.</li>
 *   <li>A GP invoice used by a payment (payment_details) cannot be deleted. A member deletes only a pending
 *       GP invoice; an administrator may also delete a validated one.</li>
 *   <li>Every status given is written to gp_invoice_status_history.</li>
 * </ul>
 * The rules are checked here, whatever the screen shows.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class GpInvoiceService {

    /** Rows per page of the GP invoice list. */
    public static final int LIST_PAGE_SIZE = 10;

    /** Rows per page of the status history. */
    public static final int HISTORY_PAGE_SIZE = 5;

    private final GpInvoiceRepository gpInvoiceRepository;
    private final GpInvoiceStatusRepository statusRepository;
    private final GpInvoiceStatusHistoryRepository historyRepository;
    private final PaymentDetailsRepository detailsRepository;
    private final CurrencyRepository currencyRepository;
    private final AppUserRepository appUserRepository;
    private final PaymentMatchingService matchingService;

    @Transactional(readOnly = true)
    /** @param used true = used by a payment, false = unused, null = all */
    public Page<GpInvoice> findPage(String reference, Integer statusId, Boolean used, int page) {
        String pattern = PageSupport.containsPattern(reference);
        return PageSupport.query(page, LIST_PAGE_SIZE,
                pageable -> gpInvoiceRepository.search(pattern, statusId, used, pageable));
    }

    @Transactional(readOnly = true)
    public GpInvoice findById(Integer id) {
        return gpInvoiceRepository.findWithReferencesByIdGpInvoice(id)
                .orElseThrow(() -> new NotFoundException("GP invoice"));
    }

    /** Every GP invoice, by reference (list of the payment view). */
    @Transactional(readOnly = true)
    public List<GpInvoice> findAll() {
        return gpInvoiceRepository.findAllByOrderByReferenceAsc();
    }

    @Transactional(readOnly = true)
    public List<GpInvoiceStatus> findStatuses() {
        return statusRepository.findAllByOrderByIdGpInvoiceStatusAsc();
    }

    /** The payment that uses this GP invoice, if any. */
    @Transactional(readOnly = true)
    public Optional<Payment> findPayment(Integer idGpInvoice) {
        return detailsRepository.findFirstByGpInvoice_IdGpInvoice(idGpInvoice).map(PaymentDetails::getPayment);
    }

    /** The payment of each assigned GP invoice among the given ones (key: id of the GP invoice). */
    @Transactional(readOnly = true)
    public Map<Integer, Payment> findPayments(Collection<GpInvoice> gpInvoices) {
        if (gpInvoices.isEmpty()) {
            return Map.of();
        }
        // A GP invoice belongs to one payment only (unique index): one link per GP invoice.
        return detailsRepository.findByGpInvoice_IdGpInvoiceIn(
                        gpInvoices.stream().map(GpInvoice::getIdGpInvoice).toList()).stream()
                .collect(Collectors.toMap(detail -> detail.getGpInvoice().getIdGpInvoice(), PaymentDetails::getPayment));
    }

    @Transactional(readOnly = true)
    public Page<GpInvoiceStatusHistory> findHistoryPage(Integer idGpInvoice, int page) {
        return PageSupport.query(page, HISTORY_PAGE_SIZE,
                pageable -> historyRepository
                        .findByGpInvoice_IdGpInvoiceOrderByDateAddDescIdGpInvoiceStatusHistoryDesc(
                                idGpInvoice, pageable));
    }

    public GpInvoiceFormDto toForm(GpInvoice gpInvoice) {
        GpInvoiceFormDto form = new GpInvoiceFormDto();
        form.setIdGpInvoice(gpInvoice.getIdGpInvoice());
        form.setReference(gpInvoice.getReference());
        form.setAmount(gpInvoice.getAmount());
        form.setCurrencyId(gpInvoice.getCurrency().getIdCurrency());
        form.setDateInvoice(gpInvoice.getDateInvoice());
        return form;
    }

    /** New GP invoice: always PENDING VALIDATION, with the first row of its history. */
    public GpInvoice create(GpInvoiceFormDto form, Integer actorId) {
        GpInvoice gpInvoice = new GpInvoice();
        fill(gpInvoice, form);
        GpInvoiceStatus pending = findStatus(GpInvoiceStatus.PENDING_VALIDATION);
        gpInvoice.setStatus(pending);
        GpInvoice saved = gpInvoiceRepository.save(gpInvoice);
        writeHistory(saved, pending, actorId, "Created");
        return saved;
    }

    /**
     * Updates a GP invoice. A VALIDATED one that really changes goes back to PENDING VALIDATION, and the payment that
     * uses it gets its status recalculated (its amount or its validation may change the matching).
     */
    public GpInvoice update(Integer id, GpInvoiceFormDto form, Integer actorId) {
        GpInvoice gpInvoice = findById(id);
        String before = signature(gpInvoice);
        fill(gpInvoice, form);
        if (before.equals(signature(gpInvoice))) {
            return gpInvoice;
        }
        if (gpInvoice.isValidated()) {
            GpInvoiceStatus pending = findStatus(GpInvoiceStatus.PENDING_VALIDATION);
            gpInvoice.setStatus(pending);
            writeHistory(gpInvoice, pending, actorId, "Back to pending validation after an update");
        }
        findPayment(id).ifPresent(payment -> matchingService.recordHistory(List.of(), payment.getIdPayment(), null,
                false, "GP invoice " + gpInvoice.getReference() + " updated", actorId));
        return gpInvoice;
    }

    /**
     * Administrators only: PENDING VALIDATION -> VALIDATED. The payment that uses it gets its status recalculated
     * (it leaves PENDING GP VALIDATION when this was its last GP invoice to validate).
     */
    public GpInvoice validate(Integer id, Integer actorId, boolean admin) {
        GpInvoice gpInvoice = findById(id);
        if (!admin) {
            throw new BusinessException("GP invoice " + gpInvoice.getReference()
                    + " cannot be validated: only an administrator can validate a GP invoice.");
        }
        if (gpInvoice.isValidated()) {
            throw new BusinessException("GP invoice " + gpInvoice.getReference()
                    + " cannot be validated: it is already validated.");
        }
        GpInvoiceStatus validated = findStatus(GpInvoiceStatus.VALIDATED);
        gpInvoice.setStatus(validated);
        writeHistory(gpInvoice, validated, actorId, "Validated");
        findPayment(id).ifPresent(payment -> matchingService.recordHistory(List.of(), payment.getIdPayment(), null,
                false, "GP invoice " + gpInvoice.getReference() + " validated", actorId));
        return gpInvoice;
    }

    /** Refused while a payment uses it; a validated one can be deleted by an administrator only. */
    public void delete(Integer id, boolean admin) {
        GpInvoice gpInvoice = findById(id);
        findPayment(id).ifPresent(payment -> {
            throw new BusinessException("GP invoice " + gpInvoice.getReference()
                    + " cannot be deleted: it is used by payment " + payment.getLabel()
                    + ". Remove it from that payment first.");
        });
        if (gpInvoice.isValidated() && !admin) {
            throw new BusinessException("GP invoice " + gpInvoice.getReference()
                    + " cannot be deleted: it is validated, and only an administrator"
                    + " can delete a validated GP invoice.");
        }
        historyRepository.deleteByGpInvoice_IdGpInvoice(id);
        gpInvoiceRepository.delete(gpInvoice);
    }

    /** Checks the form and copies it to the GP invoice. */
    private void fill(GpInvoice gpInvoice, GpInvoiceFormDto form) {
        String reference = form.getReference() == null ? "" : form.getReference().trim();
        if (reference.isEmpty()) {
            throw new BusinessException("GP ID is required.");
        }
        PaymentService.checkLength(reference, 50, "GP ID");
        gpInvoiceRepository.findFirstByReferenceIgnoreCase(reference)
                .filter(other -> !other.getIdGpInvoice().equals(gpInvoice.getIdGpInvoice()))
                .ifPresent(other -> {
                    throw new BusinessException("The GP invoice cannot be saved: GP ID " + other.getReference()
                            + " already exists. Use another GP ID or edit the existing GP invoice.");
                });
        if (form.getAmount() == null || form.getAmount().signum() <= 0) {
            throw new BusinessException("Amount must be greater than zero.");
        }
        PaymentService.checkDigits(form.getAmount(), "Amount");
        if (form.getCurrencyId() == null) {
            throw new BusinessException("Currency is required.");
        }
        Currency currency = currencyRepository.findById(form.getCurrencyId())
                .orElseThrow(() -> new BusinessException("Currency not found: choose a currency in the list."));

        gpInvoice.setReference(reference);
        gpInvoice.setAmount(form.getAmount());
        gpInvoice.setCurrency(currency);
        gpInvoice.setDateInvoice(form.getDateInvoice());
    }

    /** What a change compares: a validated GP invoice goes back to pending only if one of these changes. */
    private static String signature(GpInvoice gpInvoice) {
        return String.join("|",
                gpInvoice.getReference(),
                gpInvoice.getAmount().stripTrailingZeros().toPlainString(),
                String.valueOf(gpInvoice.getCurrency().getIdCurrency()),
                Objects.toString(gpInvoice.getDateInvoice(), ""));
    }

    private void writeHistory(GpInvoice gpInvoice, GpInvoiceStatus status, Integer actorId, String note) {
        GpInvoiceStatusHistory entry = new GpInvoiceStatusHistory();
        entry.setGpInvoice(gpInvoice);
        entry.setStatus(status);
        entry.setChangedBy(appUserRepository.getReferenceById(actorId));
        entry.setNote(note);
        historyRepository.save(entry);
    }

    private GpInvoiceStatus findStatus(String code) {
        return statusRepository.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("GP invoice status not found: " + code));
    }

}
