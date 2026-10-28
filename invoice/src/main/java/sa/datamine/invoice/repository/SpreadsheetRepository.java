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

    /** Spreadsheets of a client that can be matched: they must have a received amount. */
    List<Spreadsheet> findByClient_IdClientAndReceivedAmountIsNotNullOrderByInvoiceIdAsc(Integer idClient);

    /**
     * Shared filter of the spreadsheet list. The client and country lists are only applied when their
     * flag is true (an empty IN list is not valid SQL, so callers pass a dummy id when the flag is false).
     */
    String SEARCH_FILTER = """
            where (:filterClients = false or c.idClient in :clientIds)
              and (:filterCountries = false or co.idCountry in :countryIds)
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
            """;

    @Query(value = """
            select s from Spreadsheet s
            join fetch s.client c
            join fetch c.country co
            join fetch s.invoiceCurrency
            left join fetch s.receivedCurrency
            """ + SEARCH_FILTER + " order by s.dateAdd desc, s.idSpreadsheet desc",
           countQuery = """
            select count(s) from Spreadsheet s
            join s.client c
            join c.country co
            """ + SEARCH_FILTER)
    Page<Spreadsheet> search(
            @Param("filterClients") boolean filterClients,
            @Param("clientIds") List<Integer> clientIds,
            @Param("filterCountries") boolean filterCountries,
            @Param("countryIds") List<Integer> countryIds,
            @Param("statusCode") String statusCode,
            @Param("minAmount") BigDecimal minAmount,
            @Param("maxAmount") BigDecimal maxAmount,
            @Param("dateFrom") LocalDateTime dateFrom,
            @Param("dateTo") LocalDateTime dateTo,
            Pageable pageable);

    /** Charge client, pays et devises en une seule requête(évite le N+1). */
    @EntityGraph(attributePaths = {"client", "client.country", "invoiceCurrency", "receivedCurrency"})
    @Query("select s from Spreadsheet s where s.idSpreadsheet = :id")
    Optional<Spreadsheet> findByIdWithRelations(@Param("id") Integer id);
}