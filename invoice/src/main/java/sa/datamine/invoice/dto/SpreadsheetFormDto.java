package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.multipart.MultipartFile;

@Data
public class SpreadsheetFormDto {

    private Integer idSpreadsheet;

    /** Minute precision, the format of a datetime-local input: it shows the stored value (edit) and the default (new). */
    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
    private LocalDateTime dateAdd;

    /** Value of the datetime-local input: the date to the minute (empty when not set). */
    public String getDateAddInput() {
        return dateAdd == null ? "" : dateAdd.truncatedTo(ChronoUnit.MINUTES).toString();
    }

    private Integer clientId;

    private String description;

    private String invoiceId;

    private BigDecimal invoiceAmount;

    private BigDecimal receivedAmount;

    private Integer receivedCurrencyId;

    private MultipartFile attachment;

    private String note;
}