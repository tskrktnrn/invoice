package sa.datamine.invoice.dto;

import lombok.Data;

/** Form used to link a GP invoice (chosen in the GP invoice list) to a payment. */
@Data
public class PaymentDetailsFormDto {

    private Integer gpInvoiceId;

    private String note;

}
