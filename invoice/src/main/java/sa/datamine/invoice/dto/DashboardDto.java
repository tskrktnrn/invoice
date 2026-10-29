package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class DashboardDto {

    private final long spreadsheetCount;
    private final long clientCount;
    private final BigDecimal invoicedTotal;
    private final BigDecimal receivedTotal;
    private final BigDecimal allocatedTotal;
    private final BigDecimal unallocatedTotal;
    private final long unallocatedGroupCount;
    private final Map<String, Long> spreadsheetsByStatus;
    private final List<ClientSummary> topClients;

    @Getter
    @AllArgsConstructor
    public static class ClientSummary {
        private final String name;
        private final long invoiceCount;
        private final BigDecimal invoicedTotal;
    }
}