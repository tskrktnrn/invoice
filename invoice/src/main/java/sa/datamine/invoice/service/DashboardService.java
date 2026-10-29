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

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final SpreadsheetService spreadsheetService;
    private final ClientService clientService;
    private final SpreadsheetMatchingService matchingService;

    @Transactional(readOnly = true)
    public DashboardDto load() {
        List<Spreadsheet> spreadsheets = spreadsheetService.findAll();
        Map<String, SpreadsheetMatchingDto> groups = new LinkedHashMap<>();
        Map<String, ClientAccumulator> clients = new HashMap<>();
        BigDecimal invoicedTotal = BigDecimal.ZERO;
        BigDecimal receivedTotal = BigDecimal.ZERO;

        for (Spreadsheet spreadsheet : spreadsheets) {
            invoicedTotal = invoicedTotal.add(valueOrZero(spreadsheet.getInvoiceAmount()));
            receivedTotal = receivedTotal.add(valueOrZero(spreadsheet.getReceivedAmount()));

            ClientAccumulator client = clients.computeIfAbsent(
                    spreadsheet.getClient().getName(), key -> new ClientAccumulator());
            client.invoiceCount++;
            client.invoicedTotal = client.invoicedTotal.add(valueOrZero(spreadsheet.getInvoiceAmount()));

            SpreadsheetMatchingDto group = matchingService.loadGroup(spreadsheet.getIdSpreadsheet());
            groups.putIfAbsent(groupKey(group), group);
        }

        Map<String, Long> statusCounts = new LinkedHashMap<>();
        BigDecimal allocatedTotal = BigDecimal.ZERO;
        BigDecimal unallocatedTotal = BigDecimal.ZERO;
        long unallocatedGroupCount = 0;

        for (SpreadsheetMatchingDto group : groups.values()) {
            statusCounts.merge(group.getStatus().getCode(),
                    (long) group.getSpreadsheets().size(), Long::sum);
            allocatedTotal = allocatedTotal.add(group.getGpTotal());
            unallocatedTotal = unallocatedTotal.add(group.getUnallocated());
            if (group.getUnallocated().signum() > 0) {
                unallocatedGroupCount++;
            }
        }

        List<DashboardDto.ClientSummary> topClients = clients.entrySet().stream()
                .map(entry -> new DashboardDto.ClientSummary(
                        entry.getKey(), entry.getValue().invoiceCount, entry.getValue().invoicedTotal))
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
                allocatedTotal,
                unallocatedTotal,
                unallocatedGroupCount,
                statusCounts,
                topClients);
    }

    private String groupKey(SpreadsheetMatchingDto group) {
        Set<Integer> ids = new TreeSet<>(group.getSpreadsheetIds());
        return ids.toString();
    }

    private BigDecimal valueOrZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static class ClientAccumulator {
        private long invoiceCount;
        private BigDecimal invoicedTotal = BigDecimal.ZERO;
    }
}