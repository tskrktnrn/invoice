package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class DashboardDto {

    private final long spreadsheetCount;
    private final long clientCount;
    private final BigDecimal invoicedTotal;
    private final BigDecimal receivedTotal;

    /** Sum of the GP invoice amounts of every matching group (a GP invoice is counted once). */
    private final BigDecimal gpTotal;

    /** Number of distinct GP invoices linked to at least one spreadsheet. */
    private final long gpInvoiceCount;

    /** Received money not yet covered by GP invoices, and the number of groups concerned. */
    private final BigDecimal unallocatedTotal;
    private final long unallocatedGroupCount;

    /** Number of spreadsheets per status, always one entry per status, in display order. */
    private final List<StatusCount> statusCounts;

    private final List<ClientSummary> topClients;

    @Getter
    @AllArgsConstructor
    public static class StatusCount {
        private final String code;
        private final String label;
        private final long count;
    }

    @Getter
    @AllArgsConstructor
    public static class ClientSummary {
        private final Integer id;
        private final String name;
        private final long invoiceCount;
        private final BigDecimal invoicedTotal;
    }
}
