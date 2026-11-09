package sa.datamine.invoice.service;

import sa.datamine.invoice.entity.Currency;
import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.repository.CurrencyRepository;

@RequiredArgsConstructor 
@Service 
public class CurrencyService {

    /** Rows per page of the currency list. */
    public static final int LIST_PAGE_SIZE = 10;

    /** The banks receive in USD or in ZAR only. */
    public static final List<String> RECEIVED_CODES = List.of("USD", "ZAR");

    private final CurrencyRepository currencyRepository;

    public List<Currency> findAll() {
        return currencyRepository.findAll();
    }

    public Page<Currency> findPage(int page) {
        return PageSupport.query(page, LIST_PAGE_SIZE, currencyRepository::findAllByOrderByCodeAsc);
    }

    public Currency findById(Integer id) {
        return currencyRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Currency not found"));
    }

    public Currency findUsd() {
        return currencyRepository.findByCode("USD")
                .orElseThrow(() -> new IllegalStateException("USD currency not found"));
    }

    /** Currencies of the two banks: a received amount is in one of them. */
    public List<Currency> findReceivedCurrencies() {
        return RECEIVED_CODES.stream()
                .map(code -> currencyRepository.findByCode(code)
                        .orElseThrow(() -> new IllegalStateException(code + " currency not found")))
                .toList();
    }

    public static boolean isUsd(Currency currency) {
        return currency != null && "USD".equalsIgnoreCase(currency.getCode());
    }

    /** USD is never edited, and no other currency can take its code. */
    public Currency save(Currency currency) {
        if (currency.getIdCurrency() != null && isUsd(findById(currency.getIdCurrency()))) {
            throw new IllegalArgumentException("USD cannot be edited because it is required for invoices");
        }
        if (isUsd(currency)) {
            throw new IllegalArgumentException("USD already exists");
        }
        return currencyRepository.save(currency);
    }

    public void delete(Integer id) {
        Currency currency = findById(id);
        if (isUsd(currency)) {
            throw new IllegalArgumentException("USD cannot be deleted because it is required for invoices");
        }
        currencyRepository.deleteById(id);
    }
}
