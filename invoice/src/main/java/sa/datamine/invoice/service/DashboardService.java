package sa.datamine.invoice.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.DashboardDto;
import sa.datamine.invoice.dto.DashboardDto.Bucket;
import sa.datamine.invoice.dto.DashboardDto.Part;
import sa.datamine.invoice.dto.DashboardDto.Received;
import sa.datamine.invoice.entity.PaymentStatus;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;
import sa.datamine.invoice.repository.PaymentRepository;

/** Figures of the dashboard for the payments dated in a period: a few aggregates computed by the database. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

    /** The statuses in the order of the work, from nothing done to completed; any other status goes last. */
    private static final List<String> STATUS_ORDER = List.of(
            PaymentMatchingService.NOT_MATCHED,
            PaymentMatchingService.PENDING_GP_VALIDATION,
            PaymentMatchingService.PARTIAL,
            PaymentMatchingService.NOT_RESOLVED,
            PaymentMatchingService.COMPLETED);

    private static final int TOP_CLIENTS = 8;

    /** Shown first among the currencies of Allocated and Unallocated. */
    private static final String USD = "USD";

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    private final PaymentRepository paymentRepository;
    private final PaymentHistoryRepository historyRepository;
    private final ClientBalanceService balanceService;
    private final PaymentDetailsRepository detailsRepository;
    private final PaymentService paymentService;
    private final CurrencyService currencyService;

    /** "All time": from the day of the oldest payment to today (or the newest payment when it is later). */
    public LocalDate[] allTime(LocalDate today) {
        LocalDateTime first = paymentRepository.findFirstPaymentDate();
        LocalDateTime last = paymentRepository.findLastPaymentDate();
        LocalDate to = last != null && last.toLocalDate().isAfter(today) ? last.toLocalDate() : today;
        return new LocalDate[] {first == null ? today : first.toLocalDate(), to};
    }

    /** The dashboard of the payments dated from the first to the last day, both included. */
    public DashboardDto load(LocalDate from, LocalDate to) {
        LocalDateTime start = from.atStartOfDay();
        LocalDateTime end = to.plusDays(1).atStartOfDay();

        Map<String, PaymentRepository.CurrencyTotal> totals = paymentRepository.sumReceivedByCurrency(start, end)
                .stream().collect(Collectors.toMap(PaymentRepository.CurrencyTotal::getCode, total -> total));
        long payments = totals.values().stream().mapToLong(PaymentRepository.CurrencyTotal::getPayments).sum();
        List<Received> received = currencyService.findReceivedCurrencies().stream().map(currency -> {
            PaymentRepository.CurrencyTotal total = totals.get(currency.getCode());
            return new Received(currency.getIdCurrency(), currency.getCode(),
                    total == null ? 0 : total.getPayments(), total == null ? BigDecimal.ZERO : total.getAmount());
        }).toList();

        List<Part> topClients = paymentRepository.countByClient(start, end, PageRequest.of(0, TOP_CLIENTS)).stream()
                .map(client -> new Part(String.valueOf(client.getIdClient()), client.getName(),
                        client.getPayments(), share(client.getPayments(), payments)))
                .toList();

        long withoutInvoice = paymentRepository.countWithoutInvoiceAmount(start, end);
        long withoutClient = paymentRepository.countWithoutClient(start, end);

        String unit = unit(from, to);
        return new DashboardDto(from, to, payments,
                paymentRepository.countClients(start, end),
                withoutClient,
                detailsRepository.countInPeriod(start, end),
                allocations(start, end),
                withoutInvoice, share(withoutInvoice, payments),
                share(withoutClient, payments),
                received,
                statuses(start, end, payments),
                unit,
                timeline(from, to, unit, start, end),
                topClients,
                balanceService.netByClient(topClients.stream().map(client -> Integer.valueOf(client.getKey())).toList())
                        .entrySet().stream().collect(Collectors.toMap(entry -> String.valueOf(entry.getKey()),
                                Map.Entry::getValue)));
    }

    /**
     * Allocated and Unallocated per invoice currency, USD first then by code. With no invoice amount in the period:
     * USD alone, at zero.
     */
    private List<DashboardDto.Allocation> allocations(LocalDateTime start, LocalDateTime end) {
        Map<String, BigDecimal> allocated = detailsRepository.sumAllocatedByCurrency(start, end).stream()
                .collect(Collectors.toMap(PaymentRepository.CurrencyAmount::getCode,
                        PaymentRepository.CurrencyAmount::getAmount));
        List<DashboardDto.Allocation> allocations = paymentRepository.sumInvoiceAmountsByCurrency(start, end).stream()
                .sorted(Comparator.comparing((PaymentRepository.CurrencyAmount total) -> !USD.equals(total.getCode()))
                        .thenComparing(PaymentRepository.CurrencyAmount::getCode))
                .map(invoiced -> {
                    BigDecimal covered = allocated.getOrDefault(invoiced.getCode(), BigDecimal.ZERO);
                    return new DashboardDto.Allocation(invoiced.getCode(), covered,
                            invoiced.getAmount().subtract(covered));
                })
                .toList();
        return allocations.isEmpty()
                ? List.of(new DashboardDto.Allocation(USD, BigDecimal.ZERO, BigDecimal.ZERO)) : allocations;
    }

    /** Every status with its payments. A payment without history yet is NOT MATCHED, as in the payment list. */
    private List<Part> statuses(LocalDateTime start, LocalDateTime end, long payments) {
        Map<String, Long> counts = historyRepository.countCurrentStatuses(start, end).stream()
                .collect(Collectors.toMap(PaymentHistoryRepository.StatusCount::getCode,
                        PaymentHistoryRepository.StatusCount::getPayments));
        long withoutHistory = payments - counts.values().stream().mapToLong(Long::longValue).sum();
        return paymentService.findStatuses().stream()
                .sorted(Comparator.comparingInt(DashboardService::statusRank))
                .map(status -> {
                    long count = counts.getOrDefault(status.getCode(), 0L)
                            + (PaymentMatchingService.NOT_MATCHED.equals(status.getCode()) ? withoutHistory : 0);
                    return new Part(status.getCode(), status.getValue(), count, share(count, payments));
                })
                .toList();
    }

    /** Days up to a month, weeks up to six months, months up to three years, years beyond (All time). */
    private static String unit(LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        return days <= 31 ? "day" : days <= 183 ? "week" : days <= 1096 ? "month" : "year";
    }

    /** Every day, week (Monday to Sunday), month or year of the period, the empty ones included, with its payments. */
    private List<Bucket> timeline(LocalDate from, LocalDate to, String unit, LocalDateTime start, LocalDateTime end) {
        Map<LocalDate, Long> perDay = paymentRepository.countByDay(start, end).stream()
                .collect(Collectors.toMap(PaymentRepository.DayCount::getDay, PaymentRepository.DayCount::getPayments));
        List<Bucket> buckets = new ArrayList<>();
        for (LocalDate first = from; !first.isAfter(to); ) {
            LocalDate last = switch (unit) {
                case "day" -> first;
                case "week" -> first.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
                case "year" -> first.with(TemporalAdjusters.lastDayOfYear());
                default -> first.with(TemporalAdjusters.lastDayOfMonth());
            };
            if (last.isAfter(to)) {
                last = to;
            }
            String label = switch (unit) {
                case "day" -> first.format(DAY);
                case "week" -> "Week of " + first.format(DAY);
                case "year" -> String.valueOf(first.getYear());
                default -> first.format(MONTH);
            };
            long count = first.datesUntil(last.plusDays(1)).mapToLong(day -> perDay.getOrDefault(day, 0L)).sum();
            buckets.add(new Bucket(first, last, label, count));
            first = last.plusDays(1);
        }
        return buckets;
    }

    private static int share(long count, long total) {
        return total == 0 ? 0 : (int) Math.round(count * 100.0 / total);
    }

    private static int statusRank(PaymentStatus status) {
        int index = STATUS_ORDER.indexOf(status.getCode());
        return index < 0 ? STATUS_ORDER.size() : index;
    }
}
