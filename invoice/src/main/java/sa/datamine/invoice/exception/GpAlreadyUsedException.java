package sa.datamine.invoice.exception;

/**
 * A GP invoice id can belong to a single payment. Thrown when someone tries to use an id that
 * another payment already uses; it carries that payment so the screen can link to it.
 */
public class GpAlreadyUsedException extends IllegalArgumentException {

    private final Integer paymentId;
    private final String invoiceId;

    public GpAlreadyUsedException(String gpId, Integer paymentId, String invoiceId) {
        super("GP invoice " + gpId + " is already used by payment " + invoiceId
                + ". A GP invoice can belong to one payment only.");
        this.paymentId = paymentId;
        this.invoiceId = invoiceId;
    }

    /** Id of the payment that already uses the GP invoice. */
    public Integer getPaymentId() {
        return paymentId;
    }

    /** Invoice id of that payment, for the label of the link. */
    public String getInvoiceId() {
        return invoiceId;
    }
}
