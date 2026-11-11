package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

/** Form of a GP invoice. The status is not in the form. */
@Data
public class GpInvoiceFormDto {

    private Integer idGpInvoice;

    private String reference;

    private BigDecimal amount;

    private Integer currencyId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateInvoice;
}
