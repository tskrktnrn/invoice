package sa.datamine.invoice.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import sa.datamine.invoice.entity.Currency;

public interface CurrencyRepository extends JpaRepository<Currency, Integer> {

    /** Order of every currency list: USD first (the currency proposed first), then by code. */
    String USD_FIRST = " order by case when c.code = 'USD' then 0 else 1 end, c.code";

    Optional<Currency> findByCode(String code);

    List<Currency> findByCodeIn(Collection<String> codes);

    @Query("select c from Currency c" + USD_FIRST)
    List<Currency> findAllUsdFirst();

    @Query(value = "select c from Currency c" + USD_FIRST, countQuery = "select count(c) from Currency c")
    Page<Currency> findPageUsdFirst(Pageable pageable);
}