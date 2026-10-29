package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.SpreadsheetDetails;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SpreadsheetDetailsRepository extends JpaRepository<SpreadsheetDetails, Integer> {
    
    void deleteBySpreadsheet_IdSpreadsheet(Integer idSpreadsheet);

    List<SpreadsheetDetails> findBySpreadsheet_IdSpreadsheetOrderByDateAddAsc(Integer idSpreadsheet);

    List<SpreadsheetDetails> findByGpId(String gpId);

    List<SpreadsheetDetails> findByCurrency_IdCurrency(Integer idCurrency);

    @EntityGraph(attributePaths = {"spreadsheet", "currency"})
    List<SpreadsheetDetails> findBySpreadsheet_IdSpreadsheetIn(Collection<Integer> idSpreadsheets);

    @EntityGraph(attributePaths = {"spreadsheet", "currency"})
    List<SpreadsheetDetails> findByGpIdIn(Collection<String> gpIds);

    /** The spreadsheet that already uses this GP invoice id, whatever the case of the id. */
    @EntityGraph(attributePaths = {"spreadsheet"})
    Optional<SpreadsheetDetails> findFirstByGpIdIgnoreCase(String gpId);
}