package sa.datamine.invoice.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.GpImpactDto;
import sa.datamine.invoice.dto.SpreadsheetDetailsFormDto;
import sa.datamine.invoice.dto.SpreadsheetLinkFormDto;
import sa.datamine.invoice.dto.SpreadsheetMatchingDto;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.entity.SpreadsheetDetails;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.SpreadsheetDetailsRepository;
import sa.datamine.invoice.repository.SpreadsheetHistoryRepository;
import sa.datamine.invoice.repository.SpreadsheetRepository;

/**
 * CRUD on spreadsheet_details (links between bank spreadsheets and GP invoices).
 * A GP id has a single amount and currency: they are shared by every spreadsheet linked to it.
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

    /** Spreadsheets of the same client, with a received amount, not yet in the group. */
    public List<Spreadsheet> findLinkCandidates(Spreadsheet spreadsheet, SpreadsheetMatchingDto group) {
        return spreadsheetRepository
                .findByClient_IdClientAndReceivedAmountIsNotNullOrderByInvoiceIdAsc(
                        spreadsheet.getClient().getIdClient())
                .stream()
                .filter(candidate -> !group.contains(candidate.getIdSpreadsheet()))
                .toList();
    }

    /** Detail being edited, checked against the group shown on the current view. */
    public SpreadsheetDetails findDetailInGroup(Integer idSpreadsheet, Integer idDetail) {
        SpreadsheetMatchingDto group = matchingService.loadGroup(idSpreadsheet);
        return group.getDetails().stream()
                .filter(detail -> detail.getIdSpreadsheetDetails().equals(idDetail))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("This GP link does not belong to the current view"));
    }

    public List<SpreadsheetDetails> findGpLinks(String gpId) {
        return detailsRepository.findByGpIdIn(List.of(gpId));
    }

    /**
     * Returns the impact when the GP id already exists with another amount, null when no warning is needed
     * (new GP id, or same amount).
     */
    @Transactional(readOnly = true)
    public GpImpactDto previewGpChange(Integer idSpreadsheet, SpreadsheetDetailsFormDto form) {
        validate(form);
        String gpId = form.getGpId().trim();
        checkCanAddGp(idSpreadsheet, matchingService.loadGroup(idSpreadsheet), gpId);
        List<SpreadsheetDetails> existing = detailsRepository.findByGpId(gpId);
        if (existing.isEmpty()) {
            return null;
        }
        BigDecimal currentAmount = existing.get(0).getAmount();
        if (currentAmount.compareTo(form.getAmount()) == 0) {
            return null;
        }

        SpreadsheetMatchingDto before = matchingService.loadGroup(existing.get(0).getSpreadsheet().getIdSpreadsheet());
        SpreadsheetMatchingDto current = matchingService.loadGroup(idSpreadsheet);

        Map<Integer, Spreadsheet> spreadsheets = new LinkedHashMap<>();
        before.getSpreadsheets().forEach(s -> spreadsheets.put(s.getIdSpreadsheet(), s));
        current.getSpreadsheets().forEach(s -> spreadsheets.put(s.getIdSpreadsheet(), s));

        List<SpreadsheetDetails> details = new ArrayList<>(before.getDetails());
        current.getDetails().stream()
                .filter(detail -> !before.getDetails().contains(detail))
                .forEach(details::add);

        Map<String, BigDecimal> gpAmounts = new LinkedHashMap<>(before.getGpAmounts());
        gpAmounts.putAll(current.getGpAmounts());
        gpAmounts.put(gpId, form.getAmount());

        SpreadsheetMatchingDto after = matchingService.summarize(
                new ArrayList<>(spreadsheets.values()), details, gpAmounts);
        return new GpImpactDto(gpId, currentAmount, form.getAmount(), before, after);
    }

    /** Links a GP invoice to the spreadsheet. An existing GP id keeps its amount unless the change was confirmed. */
    public SpreadsheetDetails addGp(Integer idSpreadsheet, SpreadsheetDetailsFormDto form, Integer userId) {
        validate(form);
        String gpId = form.getGpId().trim();

        SpreadsheetMatchingDto group = matchingService.loadGroup(idSpreadsheet);
        checkCanAddGp(idSpreadsheet, group, gpId);

        Currency currency = findCurrency(form.getCurrencyId());
        BigDecimal amount = form.getAmount();
        List<SpreadsheetDetails> existing = detailsRepository.findByGpId(gpId);
        Set<Integer> affected = new HashSet<>(group.getSpreadsheetIds());

        if (!existing.isEmpty()) {
            SpreadsheetDetails reference = existing.get(0);
            if (reference.getAmount().compareTo(amount) == 0) {
                currency = reference.getCurrency();
            } else if (!form.isConfirmed()) {
                throw new IllegalArgumentException("Changing the amount of GP invoice " + gpId + " must be confirmed");
            } else {
                for (SpreadsheetDetails detail : existing) {
                    detail.setAmount(amount);
                    detail.setCurrency(currency);
                }
            }
            affected.addAll(matchingService.loadGroup(reference.getSpreadsheet().getIdSpreadsheet())
                    .getSpreadsheetIds());
        }

        SpreadsheetDetails detail = new SpreadsheetDetails();
        detail.setSpreadsheet(spreadsheetRepository.getReferenceById(idSpreadsheet));
        detail.setGpId(gpId);
        detail.setAmount(amount);
        detail.setCurrency(currency);
        detailsRepository.save(detail);

        matchingService.recordHistory(affected, idSpreadsheet, detail, true, form.getNote(), userId);
        return detail;
    }

    /** Links another spreadsheet of the same client to a GP invoice of the group (GP total above received). */
    public SpreadsheetDetails linkSpreadsheet(Integer idSpreadsheet, SpreadsheetLinkFormDto form, Integer userId) {
        if (form.getLinkedSpreadsheetId() == null) {
            throw new IllegalArgumentException("Select a spreadsheet to link");
        }
        if (form.getGpId() == null || form.getGpId().isBlank()) {
            throw new IllegalArgumentException("Select the GP invoice to link");
        }

        SpreadsheetMatchingDto group = matchingService.loadGroup(idSpreadsheet);
        if (!group.canAddSpreadsheet()) {
            throw new IllegalArgumentException(
                    "A spreadsheet can only be linked while the GP total exceeds the received amount");
        }

        Spreadsheet current = spreadsheetRepository.findById(idSpreadsheet)
                .orElseThrow(() -> new IllegalArgumentException("Spreadsheet not found"));
        Spreadsheet target = spreadsheetRepository.findById(form.getLinkedSpreadsheetId())
                .orElseThrow(() -> new IllegalArgumentException("Spreadsheet to link not found"));
        if (group.contains(target.getIdSpreadsheet())) {
            throw new IllegalArgumentException("Spreadsheet " + target.getInvoiceId() + " is already in this matching");
        }
        if (!target.getClient().getIdClient().equals(current.getClient().getIdClient())) {
            throw new IllegalArgumentException("Only spreadsheets of the same client can be linked");
        }
        if (target.getReceivedAmount() == null) {
            throw new IllegalArgumentException("Spreadsheet " + target.getInvoiceId() + " has no received amount");
        }

        String gpId = form.getGpId().trim();
        SpreadsheetDetails reference = group.getDetails().stream()
                .filter(detail -> gpId.equals(detail.getGpId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("GP invoice " + gpId + " is not in this matching"));

        Set<Integer> affected = new HashSet<>(group.getSpreadsheetIds());
        affected.addAll(matchingService.loadGroup(target.getIdSpreadsheet()).getSpreadsheetIds());

        SpreadsheetDetails detail = new SpreadsheetDetails();
        detail.setSpreadsheet(target);
        detail.setGpId(gpId);
        detail.setAmount(reference.getAmount());
        detail.setCurrency(reference.getCurrency());
        detailsRepository.save(detail);

        matchingService.recordHistory(affected, target.getIdSpreadsheet(), detail, true, form.getNote(), userId);
        return detail;
    }

    /** Changes the amount (and currency) of a GP invoice on every spreadsheet linked to it. */
    public void updateGp(Integer idSpreadsheet, Integer idDetail, SpreadsheetDetailsFormDto form, Integer userId) {
        SpreadsheetDetails detail = findDetailInGroup(idSpreadsheet, idDetail);
        form.setGpId(detail.getGpId());
        validate(form);

        Currency currency = findCurrency(form.getCurrencyId());
        for (SpreadsheetDetails link : detailsRepository.findByGpId(detail.getGpId())) {
            link.setAmount(form.getAmount());
            link.setCurrency(currency);
        }

        Set<Integer> affected = matchingService.loadGroup(idSpreadsheet).getSpreadsheetIds();
        matchingService.recordHistory(affected, detail.getSpreadsheet().getIdSpreadsheet(), detail, false,
                form.getNote(), userId);
    }

    /** Removes one spreadsheet/GP link; history entries attached to it are deleted with it. */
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

    /** Same checks before the warning page and on confirm, so a confirmed change cannot be rejected afterwards. */
    private void checkCanAddGp(Integer idSpreadsheet, SpreadsheetMatchingDto group, String gpId) {
        if (!group.canAddGp()) {
            throw new IllegalArgumentException(
                    "A GP invoice can only be added while part of the received amount is unallocated");
        }
        if (detailsRepository.existsBySpreadsheet_IdSpreadsheetAndGpId(idSpreadsheet, gpId)) {
            throw new IllegalArgumentException("GP invoice " + gpId
                    + " is already linked to this spreadsheet: use Edit in GP invoice links to change its amount");
        }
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
