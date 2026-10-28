package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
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

    /** Number of categorical colours available; GP invoices beyond it share the neutral "other" colour. */
    public static final int PALETTE_SIZE = 8;

    /**
     * Colour slot of a GP invoice: its position in creation order, so the colour follows the invoice
     * and adding another GP invoice never repaints the existing ones. -1 means "other".
     */
    public int colorSlot(String gpId) {
        int index = new ArrayList<>(gpAmounts.keySet()).indexOf(gpId);
        return index >= 0 && index < PALETTE_SIZE ? index : -1;
    }

    public String colorClass(String gpId) {
        int slot = colorSlot(gpId);
        return slot < 0 ? "gp-other" : "gp-c" + slot;
    }

    /** One segment of the allocation bar (also one legend entry). Positions are percentages of the bar. */
    public record BarSegment(String label, String colorClass, String x, String width, BigDecimal amount) {
    }

    /** Largest of the two totals: the bar is drawn from 0 to this value. */
    public BigDecimal getBarScale() {
        return receivedTotal.max(gpTotal);
    }

    /** GP invoice amounts laid end to end on a bar scaled to {@link #getBarScale()}; extra GP invoices fold into "Other". */
    public List<BarSegment> getSegments() {
        BigDecimal scale = getBarScale();
        List<BarSegment> segments = new ArrayList<>();
        if (scale.signum() <= 0) {
            return segments;
        }

        BigDecimal cursor = BigDecimal.ZERO;
        BigDecimal other = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> entry : gpAmounts.entrySet()) {
            if (colorSlot(entry.getKey()) < 0) {
                other = other.add(entry.getValue());
                continue;
            }
            segments.add(segment(entry.getKey(), colorClass(entry.getKey()), cursor, entry.getValue(), scale));
            cursor = cursor.add(entry.getValue());
        }
        if (other.signum() > 0) {
            segments.add(segment("Other", "gp-other", cursor, other, scale));
        }
        return segments;
    }

    /** Position of the received total on the bar, only when the GP invoices exceed it; null otherwise. */
    public String getReceivedMarker() {
        if (!canAddSpreadsheet() || receivedTotal.signum() <= 0) {
            return null;
        }
        return percent(receivedTotal, getBarScale());
    }

    private BarSegment segment(String label, String colorClass, BigDecimal start, BigDecimal amount,
            BigDecimal scale) {
        return new BarSegment(label, colorClass, percent(start, scale), percent(amount, scale), amount);
    }

    private String percent(BigDecimal value, BigDecimal scale) {
        return value.multiply(BigDecimal.valueOf(100))
                .divide(scale, 3, RoundingMode.HALF_UP)
                .toPlainString();
    }
}
