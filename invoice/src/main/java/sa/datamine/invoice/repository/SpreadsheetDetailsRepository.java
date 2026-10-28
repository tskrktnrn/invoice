package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.SpreadsheetDetails;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SpreadsheetDetailsRepository extends JpaRepository<SpreadsheetDetails, Integer> {
    
    void deleteBySpreadsheet_IdSpreadsheet(Integer idSpreadsheet);

    List<SpreadsheetDetails> findBySpreadsheet_IdSpreadsheetOrderByDateAddAsc(Integer idSpreadsheet);

    List<SpreadsheetDetails> findByGpId(String gpId);

    List<SpreadsheetDetails> findByCurrency_IdCurrency(Integer idCurrency);
}