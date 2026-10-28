package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.Spreadsheet;
import java.util.List;
import java.util.Optional;
import java.math.BigDecimal;
import java.time.LocalDateTime;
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

        @Query("""
            select distinct s from Spreadsheet s
            join fetch s.client c
            join fetch c.country
            join fetch s.invoiceCurrency
            left join fetch s.receivedCurrency
            where (:clientName is null or lower(c.name) like lower(concat('%', :clientName, '%')))
              and (:minAmount is null or s.invoiceAmount >= :minAmount)
              and (:maxAmount is null or s.invoiceAmount <= :maxAmount)
              and (:dateFrom is null or s.dateAdd >= :dateFrom)
              and (:dateTo is null or s.dateAdd < :dateTo)
              and (:statusCode is null or exists (
                select h from SpreadsheetHistory h
                where h.spreadsheet = s
                  and h.spreadsheetStatus.code = :statusCode
                  and h.dateAdd = (
                    select max(latest.dateAdd) from SpreadsheetHistory latest
                    where latest.spreadsheet = s
                  )
              ))
            order by s.dateAdd desc
            """)
        List<Spreadsheet> search(
            @Param("clientName") String clientName,
            @Param("statusCode") String statusCode,
            @Param("minAmount") BigDecimal minAmount,
            @Param("maxAmount") BigDecimal maxAmount,
            @Param("dateFrom") LocalDateTime dateFrom,
            @Param("dateTo") LocalDateTime dateTo);

    /** Charge client, pays et devises en une seule requête(évite le N+1). */
    @EntityGraph(attributePaths = {"client", "client.country", "invoiceCurrency", "receivedCurrency"})
    @Query("select s from Spreadsheet s where s.idSpreadsheet = :id")
    Optional<Spreadsheet> findByIdWithRelations(@Param("id") Integer id);
}