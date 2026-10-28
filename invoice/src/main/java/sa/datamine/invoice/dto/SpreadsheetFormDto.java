package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import lombok.Data;

@Data
public class SpreadsheetFormDto {

    private Integer idSpreadsheet;

    private Integer clientId;

    private String description;

    private String invoiceId;

    private BigDecimal invoiceAmount;

    private Integer invoiceCurrencyId;

    private BigDecimal receivedAmount;

    private Integer receivedCurrencyId;
}