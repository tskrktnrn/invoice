package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.multipart.MultipartFile;

@Data
public class PaymentFormDto {

    private Integer idPayment;

    /** The day of the payment (no time on the screens). */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate datePayment;

    private Integer clientId;

    private String description;

    private BigDecimal invoiceAmount;

    private Integer invoiceCurrencyId;

    private BigDecimal whtAmount;

    private BigDecimal receivedAmount;

    private Integer receivedCurrencyId;

    private MultipartFile attachment;

    private String note;
}