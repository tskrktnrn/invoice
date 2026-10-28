package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

@Data
public class SpreadsheetFormDto {

    private Integer idSpreadsheet;

    private LocalDateTime dateAdd;

    private Integer clientId;

    private String description;

    private String invoiceId;

    private BigDecimal invoiceAmount;

    private Integer invoiceCurrencyId;

    private BigDecimal receivedAmount;

    private Integer receivedCurrencyId;

    private MultipartFile attachment;

    private String note;
}