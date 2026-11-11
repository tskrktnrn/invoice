package sa.datamine.invoice.exception;

import lombok.Getter;

/**
 * A refusal that belongs to one field of a form (email already used, own role...): the controller shows it under
 * that field (BindingResult.rejectValue), not above the form.
 */
@Getter
public class FieldException extends BusinessException {

    /** Name of the field of the form object, as in th:field. */
    private final String field;

    public FieldException(String field, String message) {
        super(message);
        this.field = field;
    }
}
