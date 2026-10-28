package sa.datamine.invoice.exception;

public class EmailAlreadyUsedException extends RuntimeException {
    public EmailAlreadyUsedException(String email) {
        super("An account already used the email " + email);
    }
}
