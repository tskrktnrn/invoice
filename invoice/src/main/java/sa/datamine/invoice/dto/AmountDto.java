package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** An amount in one currency (code): one line of a total kept per currency, since there is no exchange rate yet. */
@Getter
@AllArgsConstructor
public class AmountDto {

    private final String currency;

    private final BigDecimal amount;

    public boolean isNegative() {
        return amount.signum() < 0;
    }
}
