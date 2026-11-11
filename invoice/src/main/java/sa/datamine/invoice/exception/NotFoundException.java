package sa.datamine.invoice.exception;

/**
 * The record of the page or of the action does not exist (any more). Opening its page gives the 404 page with this
 * message (GlobalExceptionHandler); an action caught by its controller shows it as an error message.
 * A value chosen in a form that no longer exists is not this exception: it is a BusinessException of the form.
 */
public class NotFoundException extends BusinessException {

    /** @param subject what is missing, as the screens name it: "Payment", "GP invoice"... */
    public NotFoundException(String subject) {
        super(subject + " not found: it does not exist or has been deleted.");
    }
}
