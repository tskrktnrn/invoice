package sa.datamine.invoice.exception;

/**
 * A refusal, or a failure the user can act on, explained to the user (CONVENTIONS.md, "Messages"). Its message is
 * shown as it is, so it follows the format "Subject cannot be done: reason. What to do." A controller catches it and
 * shows it as an error message; one that no controller catches gets the 400 page (GlobalExceptionHandler).
 * Any other exception is a bug: the user only sees the generic 500 page.
 */
public class BusinessException extends RuntimeException {

    public BusinessException(String message) {
        super(message);
    }

    public BusinessException(String message, Throwable cause) {
        super(message, cause);
    }
}
