package sa.datamine.invoice.dto;

import lombok.Data;

/** Form used to link another spreadsheet (same client) to a GP invoice of the current matching group. */
@Data
public class SpreadsheetLinkFormDto {

    private Integer linkedSpreadsheetId;

    private String gpId;

    private String note;
}
