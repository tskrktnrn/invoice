package sa.datamine.invoice.service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.repository.CurrencyRepository;

/** Currencies. USD is always listed and proposed first, and it is never edited nor deleted. */
@Service
@RequiredArgsConstructor
public class CurrencyService {

    /** Rows per page of the currency list. */
    public static final int LIST_PAGE_SIZE = 10;

    /** The banks receive in USD or in ZAR only. */
    public static final List<String> RECEIVED_CODES = List.of("USD", "ZAR");

    private final CurrencyRepository currencyRepository;

    /** Every currency, USD first. */
    public List<Currency> findAll() {
        return currencyRepository.findAllUsdFirst();
    }

    public Page<Currency> findPage(int page) {
        return PageSupport.query(page, LIST_PAGE_SIZE, currencyRepository::findPageUsdFirst);
    }

    public Currency findById(Integer id) {
        return currencyRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Currency not found"));
    }

    /** USD: the currency proposed by default in the forms. */
    public Currency findUsd() {
        return currencyRepository.findByCode("USD")
                .orElseThrow(() -> new IllegalStateException("USD currency not found"));
    }

    /** Currencies of the two banks: a received amount is in one of them. */
    public List<Currency> findReceivedCurrencies() {
        return currencyRepository.findByCodeIn(RECEIVED_CODES).stream()
                .sorted(Comparator.comparingInt(currency -> RECEIVED_CODES.indexOf(currency.getCode())))
                .toList();
    }

    public static boolean isUsd(Currency currency) {
        return currency != null && "USD".equalsIgnoreCase(currency.getCode());
    }

    /** USD is never edited; a code is stored in capitals and used by one currency only. */
    public Currency save(Currency currency) {
        if (currency.getIdCurrency() != null && isUsd(findById(currency.getIdCurrency()))) {
            throw new IllegalArgumentException("USD cannot be edited because it is required for invoices");
        }
        if (currency.getCode() == null || currency.getCode().isBlank()
                || currency.getValue() == null || currency.getValue().isBlank()) {
            throw new IllegalArgumentException("Code and name are required");
        }
        currency.setCode(currency.getCode().trim().toUpperCase(Locale.ROOT));
        currency.setValue(currency.getValue().trim());
        currencyRepository.findByCode(currency.getCode())
                .filter(other -> !other.getIdCurrency().equals(currency.getIdCurrency()))
                .ifPresent(other -> {
                    throw new IllegalArgumentException("Currency " + other.getCode() + " already exists");
                });
        return currencyRepository.save(currency);
    }

    /** Flushed here so that a currency still used by payments or GP invoices fails now (DataIntegrityViolationException). */
    @Transactional
    public void delete(Integer id) {
        Currency currency = findById(id);
        if (isUsd(currency)) {
            throw new IllegalArgumentException("USD cannot be deleted because it is required for invoices");
        }
        currencyRepository.delete(currency);
        currencyRepository.flush();
    }
}
