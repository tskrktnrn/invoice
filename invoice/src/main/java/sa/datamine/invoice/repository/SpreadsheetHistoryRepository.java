package sa.datamine.invoice.repository;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import sa.datamine.invoice.entity.SpreadsheetHistory;

@Repository
public interface SpreadsheetHistoryRepository extends JpaRepository<SpreadsheetHistory, Integer> {

    void deleteBySpreadsheet_IdSpreadsheet(Integer idSpreadsheet);

    void deleteBySpreadsheetDetails_IdSpreadsheetDetails(Integer idSpreadsheetDetails);

    /** Latest history entry = current status of the spreadsheet. */
    @EntityGraph(attributePaths = {"spreadsheetStatus", "user"})
    Optional<SpreadsheetHistory> findFirstBySpreadsheet_IdSpreadsheetOrderByDateAddDescIdSpreadsheetHistoryDesc(
            Integer idSpreadsheet);

    /** History of one spreadsheet, newest first. */
    @EntityGraph(attributePaths = {"spreadsheetStatus", "user", "spreadsheetDetails"})
    Page<SpreadsheetHistory> findBySpreadsheet_IdSpreadsheetOrderByDateAddDescIdSpreadsheetHistoryDesc(
            Integer idSpreadsheet, Pageable pageable);
}
