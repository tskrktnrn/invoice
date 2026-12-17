package sa.datamine.invoice.dto;

import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Getter;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.GpInvoice;
import sa.datamine.invoice.entity.Payment;

/**
 * What an imported file contains (shown as it is in the preview), and the payments (debits of an unallocated file, or bank rows) and GP invoices (credits of an
 * unallocated file) it gives, saved at import.
 */
@Getter
@AllArgsConstructor
public class PaymentImportDto {

    private final String fileName;

    /** "Standard CSV", "HSBC CSV", "Standard Excel", "HSBC Excel", "Unallocated ZAR Excel" or "Unallocated USD Excel". */
    private final String format;

    /** The columns read, with the names of the file. */
    private final List<String> headers;

    /** Data rows read, as they are in the file (the header and the empty rows are not included). */
    private final List<List<String>> rows;

    /** Positions (in rows) of the rows ignored: no date, no credit (HSBC), neither debit nor credit (unallocated). */
    private final Set<Integer> ignoredRows;

    /** Positions (in rows) of the rows whose client name is not the name of one client (unallocated file). */
    private final Set<Integer> clientNotFoundRows;

    /** One payment per row taken, not saved during the preview. */
    private final List<Payment> payments;

    /** The finance comment of each payment (same order), null when none: written in its first history row. */
    private final List<String> comments;

    /** Positions (in rows) of the credits that give a GP invoice (unallocated file). */
    private final Set<Integer> gpInvoiceRows;

    /** Positions (in rows) of the credits skipped: their GP ID already exists in the database (already imported). */
    private final Set<Integer> gpExistingRows;

    /** One GP invoice per credit taken, not saved during the preview (its status is given at import). */
    private final List<GpInvoice> gpInvoices;

    /** The finance comment of each GP invoice (same order), null when none: written in its first history row. */
    private final List<String> gpComments;

    /** The client of each GP invoice (same order), found by the client name of its row; null when not found. */
    private final List<Client> gpClients;

    /** Positions (in rows) of the credits (GP invoices) linked at import to the payments of their client in the file. */
    private final Set<Integer> gpLinkedRows;

    /**
     * The GP ID given to a credit (by its position in rows) when it is not its journal entry as is: a journal entry
     * shared by several credits ("57815-2" for the second one), or a credit without journal entry ("NO JE ...").
     */
    private final Map<Integer, String> gpGeneratedReferences;

    public int getRowsRead() {
        return rows.size();
    }

    public int getImported() {
        return payments.size();
    }

    public int getIgnored() {
        return ignoredRows.size();
    }

    public int getGpImported() {
        return gpInvoices.size();
    }

    public int getGpLinked() {
        return gpLinkedRows.size();
    }

    public int getGpExisting() {
        return gpExistingRows.size();
    }

    /** Something to save: a payment or a GP invoice. */
    public boolean isReady() {
        return !payments.isEmpty() || !gpInvoices.isEmpty();
    }
}
