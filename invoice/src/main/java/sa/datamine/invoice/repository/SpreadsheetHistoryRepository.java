package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.SpreadsheetHistory;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.stereotype.Repository;

@Repository
public interface SpreadsheetHistoryRepository extends JpaRepository<SpreadsheetHistory, Integer> {
    
    void deleteBySpreadsheet_IdSpreadsheet(Integer idSpreadsheet);

    List<SpreadsheetHistory> findBySpreadsheet_IdSpreadsheetOrderByDateAddDesc(Integer idSpreadsheet);

    /** Dernière entrée d'historique = statut courant du spreadsheet. */
    @EntityGraph(attributePaths = {"spreadsheetStatus", "user"})
    Optional<SpreadsheetHistory> findFirstBySpreadsheet_IdSpreadsheetOrderByDateAddDescIdSpreadsheetHistoryDesc(
            Integer idSpreadsheet);

    List<SpreadsheetHistory> findBySpreadsheetStatus_IdSpreadsheetStatus(Integer idSpreadsheetStatus);

    List<SpreadsheetHistory> findByUser_IdUser(Integer idUser);

    /** The user appears in the history of at least one spreadsheet (so it cannot be deleted). */
    boolean existsByUser_IdUser(Integer idUser);

    List<SpreadsheetHistory> findBySpreadsheetDetails_IdSpreadsheetDetails(Integer idSpreadsheetDetails);

    @EntityGraph(attributePaths = {"spreadsheetStatus", "user", "spreadsheetDetails"})
    Page<SpreadsheetHistory> findBySpreadsheet_IdSpreadsheetOrderByDateAddDescIdSpreadsheetHistoryDesc(
            Integer idSpreadsheet, Pageable pageable);

    void deleteBySpreadsheetDetails_IdSpreadsheetDetails(Integer idSpreadsheetDetails);

    @EntityGraph(attributePaths = {"spreadsheetStatus", "user", "spreadsheetDetails"})
    List<SpreadsheetHistory> findBySpreadsheet_IdSpreadsheetOrderByDateAddDescIdSpreadsheetHistoryDesc(
            Integer idSpreadsheet);
}