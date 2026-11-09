package sa.datamine.invoice.service;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.DashboardDto;
import sa.datamine.invoice.dto.SpreadsheetMatchingDto;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.entity.SpreadsheetStatus;

@Service
@RequiredArgsConstructor
public class DashboardService {

    /** Display order of the statuses on the dashboard; any other status goes last. */
    private static final List<String> STATUS_ORDER = List.of(
            SpreadsheetMatchingService.NOT_MATCHED,
            SpreadsheetMatchingService.PARTIAL,
            SpreadsheetMatchingService.NOT_RESOLVED,
            SpreadsheetMatchingService.COMPLETED);

    private final SpreadsheetService spreadsheetService;
    private final ClientService clientService;
    private final SpreadsheetMatchingService matchingService;

    @Transactional(readOnly = true)
    public DashboardDto load() {
        List<Spreadsheet> spreadsheets = spreadsheetService.findAll();
        Map<String, SpreadsheetMatchingDto> groups = new LinkedHashMap<>();
        Map<Integer, ClientAccumulator> clients = new HashMap<>();
        BigDecimal invoicedTotal = BigDecimal.ZERO;
        BigDecimal receivedTotal = BigDecimal.ZERO;

        for (Spreadsheet spreadsheet : spreadsheets) {
            invoicedTotal = invoicedTotal.add(valueOrZero(spreadsheet.getInvoiceAmount()));
            receivedTotal = receivedTotal.add(valueOrZero(spreadsheet.getReceivedAmount()));

            if (spreadsheet.getClient() != null) {
                ClientAccumulator client = clients.computeIfAbsent(
                        spreadsheet.getClient().getIdClient(),
                        key -> new ClientAccumulator(spreadsheet.getClient().getName()));
                client.invoiceCount++;
                client.invoicedTotal = client.invoicedTotal.add(valueOrZero(spreadsheet.getInvoiceAmount()));
            }

            SpreadsheetMatchingDto group = matchingService.loadGroup(spreadsheet.getIdSpreadsheet());
            groups.putIfAbsent(groupKey(group), group);
        }

        Map<String, Long> countByStatus = new HashMap<>();
        BigDecimal gpTotal = BigDecimal.ZERO;
        long gpInvoiceCount = 0;
        BigDecimal unallocatedTotal = BigDecimal.ZERO;
        long unallocatedGroupCount = 0;

        for (SpreadsheetMatchingDto group : groups.values()) {
            // Every spreadsheet of a group shares the status of the group.
            countByStatus.merge(group.getStatus().getCode(), (long) group.getSpreadsheets().size(), Long::sum);
            gpTotal = gpTotal.add(group.getGpTotal());
            gpInvoiceCount += group.getGpAmounts().size();
            unallocatedTotal = unallocatedTotal.add(group.getUnallocated());
            if (group.getUnallocated().signum() > 0) {
                unallocatedGroupCount++;
            }
        }

        List<DashboardDto.StatusCount> statusCounts = spreadsheetService.findStatuses().stream()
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
                spreadsheets.size(),
                clientService.findAll().size(),
                invoicedTotal,
                receivedTotal,
                gpTotal,
                gpInvoiceCount,
                unallocatedTotal,
                unallocatedGroupCount,
                statusCounts,
                topClients);
    }

    private static int statusRank(SpreadsheetStatus status) {
        int index = STATUS_ORDER.indexOf(status.getCode());
        return index < 0 ? STATUS_ORDER.size() : index;
    }

    private String groupKey(SpreadsheetMatchingDto group) {
        Set<Integer> ids = new TreeSet<>(group.getSpreadsheetIds());
        return ids.toString();
    }

    private BigDecimal valueOrZero(BigDecimal value) {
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
