package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import lombok.Data;

/** Form used to link a GP (internal) invoice to a payment, or to edit a GP amount. */
@Data
public class PaymentDetailsFormDto {

    private String gpId;

    private BigDecimal amount;

    /** Stored and displayed only: no business rule uses the currency for now. */
    private Integer currencyId;

    private String note;

}
