package sa.datamine.invoice.exception;

/**
 * A GP invoice id can belong to a single payment. Thrown when someone tries to use an id that
 * another payment already uses; it carries that payment so the screen can link to it.
 */
public class GpAlreadyUsedException extends BusinessException {

    private final Integer paymentId;
    private final String paymentLabel;

    public GpAlreadyUsedException(String gpId, Integer paymentId, String paymentLabel) {
        super("GP invoice " + gpId + " cannot be linked: it is already used by payment " + paymentLabel
                + ". A GP invoice belongs to one payment only.");
        this.paymentId = paymentId;
        this.paymentLabel = paymentLabel;
    }

    /** Id of the payment that already uses the GP invoice. */
    public Integer getPaymentId() {
        return paymentId;
    }

    /** Name of that payment (client and date), for the label of the link. */
    public String getPaymentLabel() {
        return paymentLabel;
    }
}
