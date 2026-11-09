package sa.datamine.invoice.service;

import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.PaymentDetailsFormDto;
import sa.datamine.invoice.dto.PaymentMatchingDto;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;
import sa.datamine.invoice.exception.GpAlreadyUsedException;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;
import sa.datamine.invoice.repository.PaymentRepository;

/**
 * CRUD on payment_details: the GP invoices of a payment.
 * <ul>
 *   <li>A GP invoice id belongs to ONE payment only (a second use is refused).</li>
 *   <li>Adding is allowed only while the GP total is below the received amount.
 *       An addition that goes above it makes the payment NOT RESOLVED.</li>
 *   <li>Updating and deleting a GP invoice is always allowed: it is the way out of NOT RESOLVED.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PaymentDetailsService {

    private final PaymentMatchingService matchingService;
    private final PaymentRepository paymentRepository;
    private final PaymentDetailsRepository detailsRepository;
    private final PaymentHistoryRepository historyRepository;
    private final CurrencyRepository currencyRepository;

    /** Detail being edited, checked against the payment shown on the current view. */
    public PaymentDetails findDetailInGroup(Integer idPayment, Integer idDetail) {
        PaymentMatchingDto group = matchingService.loadGroup(idPayment);
        return group.getDetails().stream()
                .filter(detail -> detail.getIdPaymentDetails().equals(idDetail))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("This GP invoice does not belong to the current view"));
    }

    /** Adds a GP invoice to the payment. The status is recalculated and written to the history. */
    public PaymentDetails addGp(Integer idPayment, PaymentDetailsFormDto form, Integer userId) {
        validate(form);
        String gpId = form.getGpId().trim();

        PaymentMatchingDto group = matchingService.loadGroup(idPayment);
        checkCanAddGp(group);
        checkGpIdIsFree(idPayment, gpId);

        PaymentDetails detail = new PaymentDetails();
        detail.setPayment(paymentRepository.getReferenceById(idPayment));
        detail.setGpId(gpId);
        detail.setAmount(form.getAmount());
        detail.setCurrency(findCurrency(form.getCurrencyId()));
        detailsRepository.save(detail);

        matchingService.recordHistory(group.getPaymentIds(), idPayment, detail, true, form.getNote(), userId);
        return detail;
    }

    /** Changes the amount (and currency) of one GP invoice of the payment. Always allowed. */
    public void updateGp(Integer idPayment, Integer idDetail, PaymentDetailsFormDto form, Integer userId) {
        PaymentDetails detail = findDetailInGroup(idPayment, idDetail);
        form.setGpId(detail.getGpId());
        validate(form);

        detail.setAmount(form.getAmount());
        detail.setCurrency(findCurrency(form.getCurrencyId()));

        Set<Integer> affected = matchingService.loadGroup(idPayment).getPaymentIds();
        matchingService.recordHistory(affected, detail.getPayment().getIdPayment(), detail, false,
                form.getNote(), userId);
    }

    /** Removes one GP invoice; history entries attached to it are deleted with it. Always allowed. */
    public void deleteDetail(Integer idPayment, Integer idDetail, Integer userId) {
        PaymentDetails detail = findDetailInGroup(idPayment, idDetail);
        Set<Integer> affected = matchingService.loadGroup(idPayment).getPaymentIds();
        Integer owner = detail.getPayment().getIdPayment();

        historyRepository.deleteByPaymentDetails_IdPaymentDetails(idDetail);
        detailsRepository.delete(detail);
        detailsRepository.flush();

        matchingService.recordHistory(affected, owner, null, false, null, userId);
    }

    public void addNote(Integer idPayment, String note, Integer userId) {
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException("The note cannot be empty");
        }
        matchingService.recordHistory(List.of(), idPayment, null, false, note, userId);
    }

    /** A GP invoice can be added only while part of the received amount is still to allocate. */
    private void checkCanAddGp(PaymentMatchingDto group) {
        if (group.canAddGp()) {
            return;
        }
        if (group.isOverAllocated()) {
            throw new IllegalArgumentException("This payment is NOT RESOLVED: its GP invoices exceed the received "
                    + "amount. Update or delete a GP invoice first.");
        }
        if (group.getReceivedTotal().signum() <= 0) {
            throw new IllegalArgumentException("Set the received amount of this payment before adding a GP invoice.");
        }
        throw new IllegalArgumentException("This payment is already fully matched. "
                + "Update or delete a GP invoice to change it.");
    }

    /** A GP invoice id (compared without regard to case) belongs to one payment only. */
    private void checkGpIdIsFree(Integer idPayment, String gpId) {
        detailsRepository.findFirstByGpIdIgnoreCase(gpId).ifPresent(existing -> {
            Payment owner = existing.getPayment();
            if (owner.getIdPayment().equals(idPayment)) {
                throw new IllegalArgumentException("GP invoice " + existing.getGpId()
                        + " is already linked to this payment. Use Edit in the GP invoice links to change it.");
            }
            throw new GpAlreadyUsedException(existing.getGpId(), owner.getIdPayment(), owner.getInvoiceId());
        });
    }

    private void validate(PaymentDetailsFormDto form) {
        if (form.getGpId() == null || form.getGpId().isBlank()) {
            throw new IllegalArgumentException("GP invoice is required");
        }
        if (form.getGpId().trim().length() > 50) {
            throw new IllegalArgumentException("GP invoice cannot exceed 50 characters");
        }
        if (form.getAmount() == null || form.getAmount().signum() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        if (form.getCurrencyId() == null) {
            throw new IllegalArgumentException("Currency is required");
        }
    }

    private Currency findCurrency(Integer idCurrency) {
        return currencyRepository.findById(idCurrency)
                .orElseThrow(() -> new IllegalArgumentException("Currency not found"));
    }
}
