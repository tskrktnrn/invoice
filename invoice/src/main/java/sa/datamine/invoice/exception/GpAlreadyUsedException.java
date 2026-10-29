package sa.datamine.invoice.exception;

/**
 * A GP invoice id can belong to a single spreadsheet. Thrown when someone tries to use an id that
 * another spreadsheet already uses; it carries that spreadsheet so the screen can link to it.
 */
public class GpAlreadyUsedException extends IllegalArgumentException {

    private final Integer spreadsheetId;
    private final String invoiceId;

    public GpAlreadyUsedException(String gpId, Integer spreadsheetId, String invoiceId) {
        super("GP invoice " + gpId + " is already used by spreadsheet " + invoiceId
                + ". A GP invoice can belong to one spreadsheet only.");
        this.spreadsheetId = spreadsheetId;
        this.invoiceId = invoiceId;
    }

    /** Id of the spreadsheet that already uses the GP invoice. */
    public Integer getSpreadsheetId() {
        return spreadsheetId;
    }

    /** Invoice id of that spreadsheet, for the label of the link. */
    public String getInvoiceId() {
        return invoiceId;
    }
}
