package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.SpreadsheetStatus;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SpreadsheetStatusRepository extends JpaRepository<SpreadsheetStatus, Integer> {

    Optional<SpreadsheetStatus> findByCode(String code);

    boolean existsByCode(String code);
}