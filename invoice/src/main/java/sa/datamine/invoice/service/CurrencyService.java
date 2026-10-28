package sa.datamine.invoice.service;

import sa.datamine.invoice.entity.Currency;
import java.util.List;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.repository.CurrencyRepository;

@RequiredArgsConstructor 
@Service 
public class CurrencyService {

    private final CurrencyRepository currencyRepository;

    public List<Currency> findAll() {
        return currencyRepository.findAll();
    }

    public Currency findById(Integer id) {
        return currencyRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Currency not found"));
    }

    public Currency save(Currency Currency) {
        return currencyRepository.save(Currency);
    }

    public void delete(Integer id) {
        currencyRepository.deleteById(id);
    }


}
