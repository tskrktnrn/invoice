package sa.datamine.invoice.dto;

import java.util.List;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Getter;
import sa.datamine.invoice.entity.Payment;

/** What an imported file contains (shown as it is in the preview) and the payments it gives (saved at import). */
@Getter
@AllArgsConstructor
public class PaymentImportDto {

    private final String fileName;

    /** "Standard CSV", "HSBC CSV", "Standard Excel", "HSBC Excel" or "Unallocated Excel". */
    private final String format;

    /** The columns read, with the names of the file. */
    private final List<String> headers;

    /** Data rows read, as they are in the file (the header and the empty rows are not included). */
    private final List<List<String>> rows;

    /** Positions (in rows) of the rows ignored: no date, or no credit amount (HSBC and unallocated files). */
    private final Set<Integer> ignoredRows;

    /** Positions (in rows) of the rows whose client name is not the name of one client (unallocated file). */
    private final Set<Integer> clientNotFoundRows;

    /** One payment per row taken, not saved during the preview. */
    private final List<Payment> payments;

    /** The finance comment of each payment (same order), null when none: written in its first history row. */
    private final List<String> comments;

    public int getRowsRead() {
        return rows.size();
    }

    public int getImported() {
        return payments.size();
    }

    public int getIgnored() {
        return ignoredRows.size();
    }
}
