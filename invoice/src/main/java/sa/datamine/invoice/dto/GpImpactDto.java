package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** Impact of changing the amount of a GP invoice that is already linked to other spreadsheets. */
@Getter
@AllArgsConstructor
public class GpImpactDto {

    private final String gpId;

    private final BigDecimal currentAmount;

    private final BigDecimal newAmount;

    /** Group currently linked to the GP invoice. */
    private final SpreadsheetMatchingDto before;

    /** Group once the GP invoice is linked to the current spreadsheet with the new amount. */
    private final SpreadsheetMatchingDto after;
}
