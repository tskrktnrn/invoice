package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.SpreadsheetAttachments;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SpreadsheetAttachmentsRepository extends JpaRepository<SpreadsheetAttachments, Integer> {
    
    void deleteBySpreadsheet_IdSpreadsheet(Integer idSpreadsheet);

    List<SpreadsheetAttachments> findBySpreadsheet_IdSpreadsheetOrderByDateAddDesc(Integer idSpreadsheet);
}