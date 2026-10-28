package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.Spreadsheet;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface SpreadsheetRepository extends JpaRepository<Spreadsheet, Integer> {

    List<Spreadsheet> findByInvoiceId(String invoiceId);

    Page<Spreadsheet> findByClient_IdClient(Integer idClient, Pageable pageable);

    List<Spreadsheet> findByInvoiceCurrency_IdCurrency(Integer idCurrency);

    List<Spreadsheet> findByReceivedCurrencyIsNull();

    List<Spreadsheet> findByClient_IdClientAndReceivedAmountIsNotNullOrderByInvoiceIdAsc(Integer idClient);

    /** Charge client, pays et devises en une seule requête(évite le N+1). */
    @EntityGraph(attributePaths = {"client", "client.country", "invoiceCurrency", "receivedCurrency"})
    @Query("select s from Spreadsheet s where s.idSpreadsheet = :id")
    Optional<Spreadsheet> findByIdWithRelations(@Param("id") Integer id);
}