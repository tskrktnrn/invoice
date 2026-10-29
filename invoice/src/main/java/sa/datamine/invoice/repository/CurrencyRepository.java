package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.Currency;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CurrencyRepository extends JpaRepository<Currency, Integer> {

    Optional<Currency> findByCode(String code);

    boolean existsByCode(String code);

    Page<Currency> findAllByOrderByCodeAsc(Pageable pageable);
}