package sa.datamine.invoice.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.AmountDto;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentRepository;

/**
 * The unallocated money of a client: its net amount, the amounts received on its payments (credits) minus the
 * amounts of the GP invoices linked to them (debits), whatever their date. One amount per currency (no exchange
 * rate yet: two currencies never add up); a currency whose net is zero is left out. Positive: money received not
 * yet allocated to a GP invoice; negative: more GP invoices than money received.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClientBalanceService {

    private final PaymentRepository paymentRepository;
    private final PaymentDetailsRepository detailsRepository;

    /** The net amounts of each of the given clients (a client without any is not in the map). */
    public Map<Integer, List<AmountDto>> netByClient(Collection<Integer> clientIds) {
        if (clientIds.isEmpty()) {
            return Map.of();
        }
        Map<Integer, Map<String, BigDecimal>> nets = new HashMap<>();
        for (PaymentRepository.ClientCurrencyTotal credit : paymentRepository.sumReceivedByClient(clientIds)) {
            add(nets, credit.getIdClient(), credit.getCode(), credit.getAmount());
        }
        for (PaymentRepository.ClientCurrencyTotal debit : detailsRepository.sumGpByClient(clientIds)) {
            add(nets, debit.getIdClient(), debit.getCode(), debit.getAmount().negate());
        }
        Map<Integer, List<AmountDto>> result = new HashMap<>();
        nets.forEach((clientId, byCurrency) -> {
            List<AmountDto> amounts = new ArrayList<>();
            byCurrency.forEach((code, amount) -> {
                if (amount.signum() != 0) {
                    amounts.add(new AmountDto(code, amount));
                }
            });
            if (!amounts.isEmpty()) {
                result.put(clientId, amounts);
            }
        });
        return result;
    }

    private static void add(Map<Integer, Map<String, BigDecimal>> nets, Integer clientId, String code, BigDecimal amount) {
        nets.computeIfAbsent(clientId, key -> new TreeMap<>()).merge(code, amount, BigDecimal::add);
    }
}
