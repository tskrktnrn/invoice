package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.multipart.MultipartFile;

@Data
public class PaymentFormDto {

    private Integer idPayment;

    /** Minute precision, the format of a datetime-local input: it shows the stored value (edit) and the default (new). */
    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
    private LocalDateTime datePayment;

    /** Value of the datetime-local input: the date to the minute (empty when not set). */
    public String getDatePaymentInput() {
        return datePayment == null ? "" : datePayment.truncatedTo(ChronoUnit.MINUTES).toString();
    }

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