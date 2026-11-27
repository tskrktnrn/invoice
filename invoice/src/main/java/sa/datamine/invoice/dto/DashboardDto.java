package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * The dashboard of a period: headline figures, then three breakdowns of its payments (each one a chart and its
 * table, whose rows open the payment list with the same filter). Every figure counts the payments dated in the period.
 */
@Getter
@AllArgsConstructor
public class DashboardDto {

    /** First and last day of the period, both included. */
    private final LocalDate from;
    private final LocalDate to;

    private final long paymentCount;
    private final long clientCount;
    private final long withoutClientCount;

    /** GP invoices linked to the payments of the period. */
    private final long gpInvoiceCount;

    /**
     * Payments with an invoice amount, one per invoice currency (USD first; USD alone at zero when there is none):
     * Allocated = their GP invoices, Unallocated = their invoice amounts minus Allocated.
     */
    private final List<Allocation> allocations;

    /** Payments without invoice amount (matching blocked), and their share of the payments. */
    private final long withoutInvoiceCount;
    private final int withoutInvoiceShare;

    /** Share of the payments without client (their number is withoutClientCount). */
    private final int withoutClientShare;

    /** One per currency of the banks (USD first), zero when nothing was received in it. */
    private final List<Received> received;

    /** Every payment status, in the order of the work: not matched first, completed last. */
    private final List<Part> statuses;

    /** Payments per "day", "week" or "month", from the first to the last day of the period. */
    private final String timelineUnit;
    private final List<Bucket> timeline;

    /** The clients with the most payments. */
    private final List<Part> topClients;

    /** Net amount (payments minus GP invoices linked, whatever the period) of each top client, by its key (client id as text). */
    private final Map<String, List<AmountDto>> topClientsNetAmount;

    @Getter
    @AllArgsConstructor
    public static class Received {
        private final Integer currencyId;
        private final String code;
        private final long payments;
        private final BigDecimal amount;
    }

    /**
     * Allocated and Unallocated of one invoice currency. Unallocated is negative when the GP invoices exceed the
     * invoice amounts.
     */
    @Getter
    @AllArgsConstructor
    public static class Allocation {
        private final String code;
        private final BigDecimal allocated;
        private final BigDecimal unallocated;
    }

    /** A line of a breakdown. The key (a status code or a client id) is the filter of its payment list. */
    @Getter
    @AllArgsConstructor
    public static class Part {
        private final String key;
        private final String label;
        private final long payments;
        /** Share of the payments of the period, in percent. */
        private final int share;
    }

    /** A step of the timeline: its first and last day (the filter of its payment list). */
    @Getter
    @AllArgsConstructor
    public static class Bucket {
        private final LocalDate from;
        private final LocalDate to;
        private final String label;
        private final long payments;
    }
}
