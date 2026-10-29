package sa.datamine.invoice.service;

import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.SpreadsheetDetailsFormDto;
import sa.datamine.invoice.dto.SpreadsheetMatchingDto;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.entity.SpreadsheetDetails;
import sa.datamine.invoice.exception.GpAlreadyUsedException;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.SpreadsheetDetailsRepository;
import sa.datamine.invoice.repository.SpreadsheetHistoryRepository;
import sa.datamine.invoice.repository.SpreadsheetRepository;

/**
 * CRUD on spreadsheet_details: the GP invoices of a spreadsheet.
 * <ul>
 *   <li>A GP invoice id belongs to ONE spreadsheet only (a second use is refused).</li>
 *   <li>Adding is allowed only while the GP total is below the received amount.
 *       An addition that goes above it makes the spreadsheet NOT RESOLVED.</li>
 *   <li>Updating and deleting a GP invoice is always allowed: it is the way out of NOT RESOLVED.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SpreadsheetDetailsService {

    private final SpreadsheetMatchingService matchingService;
    private final SpreadsheetRepository spreadsheetRepository;
    private final SpreadsheetDetailsRepository detailsRepository;
    private final SpreadsheetHistoryRepository historyRepository;
    private final CurrencyRepository currencyRepository;

    /** Detail being edited, checked against the spreadsheet shown on the current view. */
    public SpreadsheetDetails findDetailInGroup(Integer idSpreadsheet, Integer idDetail) {
        SpreadsheetMatchingDto group = matchingService.loadGroup(idSpreadsheet);
        return group.getDetails().stream()
                .filter(detail -> detail.getIdSpreadsheetDetails().equals(idDetail))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("This GP invoice does not belong to the current view"));
    }

    /** Adds a GP invoice to the spreadsheet. The status is recalculated and written to the history. */
    public SpreadsheetDetails addGp(Integer idSpreadsheet, SpreadsheetDetailsFormDto form, Integer userId) {
        validate(form);
        String gpId = form.getGpId().trim();

        SpreadsheetMatchingDto group = matchingService.loadGroup(idSpreadsheet);
        checkCanAddGp(group);
        checkGpIdIsFree(idSpreadsheet, gpId);

        SpreadsheetDetails detail = new SpreadsheetDetails();
        detail.setSpreadsheet(spreadsheetRepository.getReferenceById(idSpreadsheet));
        detail.setGpId(gpId);
        detail.setAmount(form.getAmount());
        detail.setCurrency(findCurrency(form.getCurrencyId()));
        detailsRepository.save(detail);

        matchingService.recordHistory(group.getSpreadsheetIds(), idSpreadsheet, detail, true, form.getNote(), userId);
        return detail;
    }

    /** Changes the amount (and currency) of one GP invoice of the spreadsheet. Always allowed. */
    public void updateGp(Integer idSpreadsheet, Integer idDetail, SpreadsheetDetailsFormDto form, Integer userId) {
        SpreadsheetDetails detail = findDetailInGroup(idSpreadsheet, idDetail);
        form.setGpId(detail.getGpId());
        validate(form);

        detail.setAmount(form.getAmount());
        detail.setCurrency(findCurrency(form.getCurrencyId()));

        Set<Integer> affected = matchingService.loadGroup(idSpreadsheet).getSpreadsheetIds();
        matchingService.recordHistory(affected, detail.getSpreadsheet().getIdSpreadsheet(), detail, false,
                form.getNote(), userId);
    }

    /** Removes one GP invoice; history entries attached to it are deleted with it. Always allowed. */
    public void deleteDetail(Integer idSpreadsheet, Integer idDetail, Integer userId) {
        SpreadsheetDetails detail = findDetailInGroup(idSpreadsheet, idDetail);
        Set<Integer> affected = matchingService.loadGroup(idSpreadsheet).getSpreadsheetIds();
        Integer owner = detail.getSpreadsheet().getIdSpreadsheet();

        historyRepository.deleteBySpreadsheetDetails_IdSpreadsheetDetails(idDetail);
        detailsRepository.delete(detail);
        detailsRepository.flush();

        matchingService.recordHistory(affected, owner, null, false, null, userId);
    }

    public void addNote(Integer idSpreadsheet, String note, Integer userId) {
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException("The note cannot be empty");
        }
        matchingService.recordHistory(List.of(), idSpreadsheet, null, false, note, userId);
    }

    /** A GP invoice can be added only while part of the received amount is still to allocate. */
    private void checkCanAddGp(SpreadsheetMatchingDto group) {
        if (group.canAddGp()) {
            return;
        }
        if (group.isOverAllocated()) {
            throw new IllegalArgumentException("This spreadsheet is NOT RESOLVED: its GP invoices exceed the received "
                    + "amount. Update or delete a GP invoice first.");
        }
        if (group.getReceivedTotal().signum() <= 0) {
            throw new IllegalArgumentException("Set the received amount of this spreadsheet before adding a GP invoice.");
        }
        throw new IllegalArgumentException("This spreadsheet is already fully matched. "
                + "Update or delete a GP invoice to change it.");
    }

    /** A GP invoice id (compared without regard to case) belongs to one spreadsheet only. */
    private void checkGpIdIsFree(Integer idSpreadsheet, String gpId) {
        detailsRepository.findFirstByGpIdIgnoreCase(gpId).ifPresent(existing -> {
            Spreadsheet owner = existing.getSpreadsheet();
            if (owner.getIdSpreadsheet().equals(idSpreadsheet)) {
                throw new IllegalArgumentException("GP invoice " + existing.getGpId()
                        + " is already linked to this spreadsheet. Use Edit in the GP invoice links to change it.");
            }
            throw new GpAlreadyUsedException(existing.getGpId(), owner.getIdSpreadsheet(), owner.getInvoiceId());
        });
    }

    private void validate(SpreadsheetDetailsFormDto form) {
        if (form.getGpId() == null || form.getGpId().isBlank()) {
            throw new IllegalArgumentException("GP ID is required");
        }
        if (form.getGpId().trim().length() > 50) {
            throw new IllegalArgumentException("GP ID cannot exceed 50 characters");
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
