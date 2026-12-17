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
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.GpAlreadyUsedException;
import sa.datamine.invoice.repository.GpInvoiceRepository;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;

/**
 * CRUD on payment_details: the GP invoices of a payment.
 * <ul>
 *   <li>A GP invoice id belongs to ONE payment only (a second use is refused).</li>
 *   <li>Adding is allowed while the invoice amount is missing (the payment stays NOT MATCHED) or while the GP
 *       total is below it. An addition that goes above it makes the payment NOT RESOLVED.</li>
 *   <li>Updating and deleting a GP invoice is always allowed: it is the way out of NOT RESOLVED.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PaymentDetailsService {

    private final PaymentMatchingService matchingService;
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
                .orElseThrow(() -> new BusinessException(
                        "This GP invoice link cannot be changed: it does not belong to this payment."
                                + " Reload the payment and try again."));
    }

    /** Adds a GP invoice to the payment. The status is recalculated and written to the history. */
    public PaymentDetails addGp(Integer idPayment, PaymentDetailsFormDto form, Integer userId) {
        GpInvoice gpInvoice = findGpInvoice(form.getGpInvoiceId());

        PaymentMatchingDto group = matchingService.loadGroup(idPayment);
        checkCanAddGp(group);
        checkGpInvoiceIsFree(group, gpInvoice);

        // Linked payments: the GP invoice links of the group are carried by its oldest payment.
        PaymentDetails detail = new PaymentDetails();
        detail.setPayment(group.getGroup().getCarrier());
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
            checkGpInvoiceIsFree(group, gpInvoice);
            detail.setGpInvoice(gpInvoice);
        }

        matchingService.recordHistory(group.getPaymentIds(), detail.getPayment().getIdPayment(), detail, false,
                form.getNote(), userId);
        return detail;
    }

    /** Removes one GP invoice; its history entries are kept, without their link to it. Always allowed. */
    public void deleteDetail(Integer idPayment, Integer idDetail, Integer userId) {
        PaymentMatchingDto group = matchingService.loadGroup(idPayment);
        PaymentDetails detail = findDetail(group, idDetail);
        Set<Integer> affected = group.getPaymentIds();
        Integer owner = detail.getPayment().getIdPayment();

        historyRepository.detachFromPaymentDetails(List.of(idDetail));
        detailsRepository.delete(detail);
        detailsRepository.flush();

        matchingService.recordHistory(affected, owner, null, false, null, userId);
    }

    public void addNote(Integer idPayment, String note, Integer userId) {
        if (note == null || note.isBlank()) {
            throw new BusinessException("Note is required.");
        }
        matchingService.recordHistory(List.of(), idPayment, null, false, note, userId);
    }

    /** A GP invoice can be added while the invoice amount is unknown or not fully covered yet. */
    private void checkCanAddGp(PaymentMatchingDto group) {
        if (group.canAddGp()) {
            return;
        }
        if (group.isOverAllocated()) {
            throw new BusinessException("No GP invoice can be added: the payment is NOT RESOLVED,"
                    + " its GP invoices exceed the invoice amount. Update or delete a GP invoice first.");
        }
        throw new BusinessException("No GP invoice can be added: the payment is already fully matched. "
                + "Update or delete a GP invoice to change it.");
    }

    /** A GP invoice belongs to one payment only. */
    private void checkGpInvoiceIsFree(PaymentMatchingDto group, GpInvoice gpInvoice) {
        detailsRepository.findFirstByGpInvoice_IdGpInvoice(gpInvoice.getIdGpInvoice()).ifPresent(existing -> {
            Payment owner = existing.getPayment();
            if (group.getPaymentIds().contains(owner.getIdPayment())) {
                throw new BusinessException("GP invoice " + existing.getGpId()
                        + " cannot be linked: it is already linked to this payment."
                        + " Use Edit in the GP invoice links to change it.");
            }
            throw new GpAlreadyUsedException(existing.getGpId(), owner.getIdPayment(), owner.getLabel());
        });
    }

    private GpInvoice findGpInvoice(Integer idGpInvoice) {
        if (idGpInvoice == null) {
            throw new BusinessException("GP invoice is required.");
        }
        return gpInvoiceRepository.findById(idGpInvoice)
                .orElseThrow(() -> new BusinessException("GP invoice not found: choose a GP invoice in the list."));
    }
}
