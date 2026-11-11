package sa.datamine.invoice.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.DashboardDto;
import sa.datamine.invoice.dto.PaymentMatchingDto;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentStatus;

@Service
@RequiredArgsConstructor
public class DashboardService {

    /** Display order of the statuses on the dashboard; any other status goes last. */
    private static final List<String> STATUS_ORDER = List.of(
            PaymentMatchingService.NOT_MATCHED,
            PaymentMatchingService.PENDING_GP_VALIDATION,
            PaymentMatchingService.PARTIAL,
            PaymentMatchingService.NOT_RESOLVED,
            PaymentMatchingService.COMPLETED);

    private final PaymentService paymentService;
    private final ClientService clientService;
    private final PaymentMatchingService matchingService;

    @Transactional(readOnly = true)
    public DashboardDto load() {
        List<Payment> payments = paymentService.findAll();
        List<PaymentMatchingDto> groups = new ArrayList<>();
        Set<Integer> grouped = new HashSet<>();
        Map<Integer, ClientAccumulator> clients = new HashMap<>();
        BigDecimal invoicedTotal = BigDecimal.ZERO;
        BigDecimal receivedTotal = BigDecimal.ZERO;

        for (Payment payment : payments) {
            invoicedTotal = invoicedTotal.add(valueOrZero(payment.getInvoiceAmount()));
            receivedTotal = receivedTotal.add(payment.getReceivedAmount());

            // An imported payment has no client until one is selected.
            if (payment.getClient() != null) {
                ClientAccumulator client = clients.computeIfAbsent(
                        payment.getClient().getIdClient(),
                        key -> new ClientAccumulator(payment.getClient().getName()));
                client.invoiceCount++;
                client.invoicedTotal = client.invoicedTotal.add(valueOrZero(payment.getInvoiceAmount()));
            }

            // A group is loaded once: its other payments are then already grouped.
            if (grouped.add(payment.getIdPayment())) {
                PaymentMatchingDto group = matchingService.loadGroup(payment.getIdPayment());
                grouped.addAll(group.getPaymentIds());
                groups.add(group);
            }
        }

        Map<String, Long> countByStatus = new HashMap<>();
        BigDecimal gpTotal = BigDecimal.ZERO;
        long gpInvoiceCount = 0;
        BigDecimal unallocatedTotal = BigDecimal.ZERO;
        long unallocatedGroupCount = 0;

        for (PaymentMatchingDto group : groups) {
            // Every payment of a group shares the status of the group.
            countByStatus.merge(group.getStatus().getCode(), (long) group.getPayments().size(), Long::sum);
            gpTotal = gpTotal.add(group.getGpTotal());
            gpInvoiceCount += group.getGpAmounts().size();
            unallocatedTotal = unallocatedTotal.add(group.getUnallocated());
            if (group.getUnallocated().signum() > 0) {
                unallocatedGroupCount++;
            }
        }

        List<DashboardDto.StatusCount> statusCounts = paymentService.findStatuses().stream()
                .sorted(Comparator.comparingInt(DashboardService::statusRank))
                .map(status -> new DashboardDto.StatusCount(
                        status.getCode(), status.getValue(), countByStatus.getOrDefault(status.getCode(), 0L)))
                .toList();

        List<DashboardDto.ClientSummary> topClients = clients.entrySet().stream()
                .map(entry -> new DashboardDto.ClientSummary(
                        entry.getKey(), entry.getValue().name,
                        entry.getValue().invoiceCount, entry.getValue().invoicedTotal))
                .sorted(Comparator.comparingLong(DashboardDto.ClientSummary::getInvoiceCount)
                        .reversed()
                        .thenComparing(DashboardDto.ClientSummary::getInvoicedTotal, Comparator.reverseOrder())
                        .thenComparing(DashboardDto.ClientSummary::getName))
                .limit(10)
                .toList();

        return new DashboardDto(
                payments.size(),
                clientService.count(),
                invoicedTotal,
                receivedTotal,
                gpTotal,
                gpInvoiceCount,
                unallocatedTotal,
                unallocatedGroupCount,
                statusCounts,
                topClients);
    }

    private static int statusRank(PaymentStatus status) {
        int index = STATUS_ORDER.indexOf(status.getCode());
        return index < 0 ? STATUS_ORDER.size() : index;
    }

    /** The invoice amount is optional. */
    private static BigDecimal valueOrZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static class ClientAccumulator {
        private final String name;
        private long invoiceCount;
        private BigDecimal invoicedTotal = BigDecimal.ZERO;

        private ClientAccumulator(String name) {
            this.name = name;
        }
    }
}
