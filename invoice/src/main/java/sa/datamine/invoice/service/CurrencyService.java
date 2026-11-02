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

    public Currency save(Currency currency) {
        return currencyRepository.save(currency);
    }

    public void delete(Integer id) {
        Currency currency = findById(id);
        if ("USD".equalsIgnoreCase(currency.getCode())) {
            throw new IllegalArgumentException("USD cannot be deleted because it is required for invoices");
        }
        currencyRepository.deleteById(id);
    }
}
