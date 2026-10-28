package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AllArgsConstructor;
import lombok.Getter;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.entity.SpreadsheetDetails;
import sa.datamine.invoice.entity.SpreadsheetStatus;

/**
 * Matching group: every spreadsheet and GP invoice connected through spreadsheet_details.
 * Opening any spreadsheet of the group shows the same group, and the status is shared by all of them.
 */
@Getter
@AllArgsConstructor
public class SpreadsheetMatchingDto {

    private final List<Spreadsheet> spreadsheets;

    private final List<SpreadsheetDetails> details;

    /** One amount per distinct GP id: a GP invoice is counted once even when linked to several spreadsheets. */
    private final Map<String, BigDecimal> gpAmounts;

    private final BigDecimal receivedTotal;

    private final BigDecimal gpTotal;

    private final SpreadsheetStatus status;

    public Set<Integer> getSpreadsheetIds() {
        return spreadsheets.stream()
                .map(Spreadsheet::getIdSpreadsheet)
                .collect(Collectors.toSet());
    }

    public boolean contains(Integer idSpreadsheet) {
        return getSpreadsheetIds().contains(idSpreadsheet);
    }

    public boolean hasDetails() {
        return !details.isEmpty();
    }

    /** Received amount not yet covered by GP invoices (PARTIAL). */
    public BigDecimal getUnallocated() {
        return receivedTotal.subtract(gpTotal).max(BigDecimal.ZERO);
    }

    /** GP amount not yet covered by received amounts (over-allocated, NOT MATCHED). */
    public BigDecimal getRemaining() {
        return gpTotal.subtract(receivedTotal).max(BigDecimal.ZERO);
    }

    public boolean canAddGp() {
        return gpTotal.compareTo(receivedTotal) < 0;
    }

    public boolean canAddSpreadsheet() {
        return gpTotal.compareTo(receivedTotal) > 0;
    }
}
