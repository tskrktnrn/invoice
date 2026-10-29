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
import java.util.Objects;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.SpreadsheetMatchingDto;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.entity.SpreadsheetDetails;
import sa.datamine.invoice.entity.SpreadsheetHistory;
import sa.datamine.invoice.entity.SpreadsheetStatus;
import sa.datamine.invoice.repository.AppUserRepository;
import sa.datamine.invoice.repository.SpreadsheetDetailsRepository;
import sa.datamine.invoice.repository.SpreadsheetHistoryRepository;
import sa.datamine.invoice.repository.SpreadsheetRepository;
import sa.datamine.invoice.repository.SpreadsheetStatusRepository;

/**
 * Computes matching groups (bank spreadsheets <-> GP invoices, many-to-many) and their status,
 * and writes the spreadsheet history. The status is always recalculated, never edited by hand.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SpreadsheetMatchingService {

    public static final String NOT_MATCHED = "NOT MATCHED";
    public static final String NOT_RESOLVED = "NOT RESOLVED";
    public static final String PARTIAL = "PARTIAL";
    public static final String COMPLETED = "COMPLETED";

    /** Rows per page of the GP links and history tables of the spreadsheet view. */
    public static final int TABLE_PAGE_SIZE = 5;

    private static final String LINKED_CHANGE_NOTE = "Status recalculated after a change on a linked spreadsheet";

    private final SpreadsheetRepository spreadsheetRepository;
    private final SpreadsheetDetailsRepository detailsRepository;
    private final SpreadsheetHistoryRepository historyRepository;
    private final SpreadsheetStatusRepository statusRepository;
    private final AppUserRepository appUserRepository;

    /** Follows spreadsheet -> GP id -> spreadsheet links until no new detail is found. */
    public SpreadsheetMatchingDto loadGroup(Integer idSpreadsheet) {
        Set<Integer> spreadsheetIds = new HashSet<>(List.of(idSpreadsheet));
        Set<String> gpIds = new HashSet<>();
        Map<Integer, SpreadsheetDetails> details = new LinkedHashMap<>();

        boolean grown = true;
        while (grown) {
            grown = false;
            List<SpreadsheetDetails> found = new ArrayList<>(
                    detailsRepository.findBySpreadsheet_IdSpreadsheetIn(spreadsheetIds));
            if (!gpIds.isEmpty()) {
                found.addAll(detailsRepository.findByGpIdIn(gpIds));
            }
            for (SpreadsheetDetails detail : found) {
                if (details.putIfAbsent(detail.getIdSpreadsheetDetails(), detail) == null) {
                    grown = true;
                    spreadsheetIds.add(detail.getSpreadsheet().getIdSpreadsheet());
                    if (detail.getGpId() != null) {
                        gpIds.add(detail.getGpId());
                    }
                }
            }
        }

        List<Spreadsheet> spreadsheets = spreadsheetRepository.findAllById(spreadsheetIds).stream()
                .sorted(Comparator.comparing(Spreadsheet::getInvoiceId))
                .toList();
        List<SpreadsheetDetails> sortedDetails = details.values().stream()
                .sorted(Comparator.comparing(SpreadsheetDetails::getDateAdd)
                        .thenComparing(SpreadsheetDetails::getIdSpreadsheetDetails))
                .toList();

        return summarize(spreadsheets, sortedDetails, gpAmounts(sortedDetails));
    }

    /** Builds the totals and the status of a group; also used to simulate a change before applying it. */
    public SpreadsheetMatchingDto summarize(List<Spreadsheet> spreadsheets, List<SpreadsheetDetails> details,
            Map<String, BigDecimal> gpAmounts) {
        BigDecimal receivedTotal = spreadsheets.stream()
                .map(Spreadsheet::getReceivedAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal gpTotal = gpAmounts.values().stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        String code;
        if (gpAmounts.isEmpty()) {
            code = NOT_MATCHED;
        } else {
            int comparison = gpTotal.compareTo(receivedTotal);
            code = comparison < 0 ? PARTIAL : comparison == 0 ? COMPLETED : NOT_RESOLVED;
        }

        return new SpreadsheetMatchingDto(spreadsheets, details, gpAmounts, receivedTotal, gpTotal,
                findStatus(code));
    }

    public Map<String, BigDecimal> gpAmounts(Collection<SpreadsheetDetails> details) {
        Map<String, BigDecimal> amounts = new LinkedHashMap<>();
        for (SpreadsheetDetails detail : details) {
            amounts.putIfAbsent(detail.getGpId(), detail.getAmount());
        }
        return amounts;
    }

    public SpreadsheetStatus findStatus(String code) {
        return statusRepository.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("Spreadsheet status not found: " + code));
    }

    /** One page of the history of a spreadsheet, newest first. */
    @Transactional(readOnly = true)
    public Page<SpreadsheetHistory> findHistoryPage(Integer idSpreadsheet, int page) {
        return PageSupport.query(page, TABLE_PAGE_SIZE,
                pageable -> historyRepository
                        .findBySpreadsheet_IdSpreadsheetOrderByDateAddDescIdSpreadsheetHistoryDesc(
                                idSpreadsheet, pageable));
    }

    /** One page of the GP invoice links of a matching group. */
    public Page<SpreadsheetDetails> findLinksPage(SpreadsheetMatchingDto group, int page) {
        return PageSupport.of(group.getDetails(), page, TABLE_PAGE_SIZE);
    }

    /**
     * Recalculates the status of the given spreadsheets (each within its own group) and writes history:
     * the concerned spreadsheet gets an entry when it has a note, a created detail or a status change;
     * the other spreadsheets only when their status changes.
     *
     * @param spreadsheetIds spreadsheets that may be affected (group before and after the change)
     * @param concernedId    spreadsheet the user acted on, or null
     * @param detail         detail attached to the concerned entry, or null
     * @param detailCreated  true when the action created the detail
     */
    public void recordHistory(Collection<Integer> spreadsheetIds, Integer concernedId, SpreadsheetDetails detail,
            boolean detailCreated, String note, Integer userId) {
        Set<Integer> ids = new LinkedHashSet<>();
        if (concernedId != null) {
            ids.add(concernedId);
        }
        ids.addAll(spreadsheetIds);

        String trimmedNote = note == null || note.isBlank() ? null : note.trim();
        Map<Integer, SpreadsheetMatchingDto> groups = new HashMap<>();

        for (Integer id : ids) {
            SpreadsheetMatchingDto group = groups.get(id);
            if (group == null) {
                group = loadGroup(id);
                for (Integer member : group.getSpreadsheetIds()) {
                    groups.put(member, group);
                }
            }

            String latestCode = historyRepository
                    .findFirstBySpreadsheet_IdSpreadsheetOrderByDateAddDescIdSpreadsheetHistoryDesc(id)
                    .map(history -> history.getSpreadsheetStatus().getCode())
                    .orElse(null);
            boolean statusChanged = !group.getStatus().getCode().equals(latestCode);
            boolean concerned = id.equals(concernedId);

            if (!statusChanged && !(concerned && (trimmedNote != null || detailCreated))) {
                continue;
            }

            SpreadsheetHistory history = new SpreadsheetHistory();
            history.setSpreadsheet(spreadsheetRepository.getReferenceById(id));
            history.setSpreadsheetStatus(group.getStatus());
            history.setUser(appUserRepository.getReferenceById(userId));
            history.setSpreadsheetDetails(concerned ? detail : null);
            history.setNote(concerned ? trimmedNote : LINKED_CHANGE_NOTE);
            historyRepository.save(history);
        }
    }
}
