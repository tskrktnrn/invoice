package sa.datamine.invoice.service;

import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.PaymentDetailsFormDto;
import sa.datamine.invoice.dto.PaymentMatchingDto;
import sa.datamine.invoice.entity.GpInvoice;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentDetails;
import sa.datamine.invoice.exception.GpAlreadyUsedException;
import sa.datamine.invoice.repository.GpInvoiceRepository;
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
    private final GpInvoiceRepository gpInvoiceRepository;

    /** Detail being edited, checked against the payment shown on the current view. */
    public PaymentDetails findDetailInGroup(Integer idPayment, Integer idDetail) {
        return findDetail(matchingService.loadGroup(idPayment), idDetail);
    }

    private static PaymentDetails findDetail(PaymentMatchingDto group, Integer idDetail) {
        return group.getDetails().stream()
                .filter(detail -> detail.getIdPaymentDetails().equals(idDetail))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("This GP invoice does not belong to the current view"));
    }

    /** Adds a GP invoice to the payment. The status is recalculated and written to the history. */
    public PaymentDetails addGp(Integer idPayment, PaymentDetailsFormDto form, Integer userId) {
        GpInvoice gpInvoice = findGpInvoice(form.getGpInvoiceId());

        PaymentMatchingDto group = matchingService.loadGroup(idPayment);
        checkCanAddGp(group);
        checkGpInvoiceIsFree(idPayment, gpInvoice);

        PaymentDetails detail = new PaymentDetails();
        detail.setPayment(paymentRepository.getReferenceById(idPayment));
        detail.setGpInvoice(gpInvoice);
        detailsRepository.save(detail);

        matchingService.recordHistory(group.getPaymentIds(), idPayment, detail, true, form.getNote(), userId);
        return detail;
    }

    /** Replaces the GP invoice of one link of the payment and returns the link. Always allowed. */
    public PaymentDetails updateGp(Integer idPayment, Integer idDetail, PaymentDetailsFormDto form, Integer userId) {
        PaymentMatchingDto group = matchingService.loadGroup(idPayment);
        PaymentDetails detail = findDetail(group, idDetail);
        GpInvoice gpInvoice = findGpInvoice(form.getGpInvoiceId());
        if (!gpInvoice.getIdGpInvoice().equals(detail.getGpInvoice().getIdGpInvoice())) {
            checkGpInvoiceIsFree(idPayment, gpInvoice);
            detail.setGpInvoice(gpInvoice);
        }

        matchingService.recordHistory(group.getPaymentIds(), detail.getPayment().getIdPayment(), detail, false,
                form.getNote(), userId);
        return detail;
    }

    /** Removes one GP invoice; history entries attached to it are deleted with it. Always allowed. */
    public void deleteDetail(Integer idPayment, Integer idDetail, Integer userId) {
        PaymentMatchingDto group = matchingService.loadGroup(idPayment);
        PaymentDetails detail = findDetail(group, idDetail);
        Set<Integer> affected = group.getPaymentIds();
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

    /** A GP invoice belongs to one payment only. */
    private void checkGpInvoiceIsFree(Integer idPayment, GpInvoice gpInvoice) {
        detailsRepository.findFirstByGpInvoice_IdGpInvoice(gpInvoice.getIdGpInvoice()).ifPresent(existing -> {
            Payment owner = existing.getPayment();
            if (owner.getIdPayment().equals(idPayment)) {
                throw new IllegalArgumentException("GP invoice " + existing.getGpId()
                        + " is already linked to this payment. Use Edit in the GP invoice links to change it.");
            }
            throw new GpAlreadyUsedException(existing.getGpId(), owner.getIdPayment(), owner.getLabel());
        });
    }

    private GpInvoice findGpInvoice(Integer idGpInvoice) {
        if (idGpInvoice == null) {
            throw new IllegalArgumentException("GP invoice is required");
        }
        return gpInvoiceRepository.findById(idGpInvoice)
                .orElseThrow(() -> new IllegalArgumentException("GP invoice not found"));
    }
}
