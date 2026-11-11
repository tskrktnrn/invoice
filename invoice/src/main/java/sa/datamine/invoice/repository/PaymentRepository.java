package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.Payment;
import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Integer> {

    /**
     * Shared filter of the payment list. The client and country lists are only applied when their
     * flag is true (an empty IN list is not valid SQL, so callers pass a dummy id when the flag is false).
     */
    String SEARCH_FILTER = """
            where (:filterClients = false or c.idClient in :clientIds)
              and (:filterCountries = false or co.idCountry in :countryIds)
              and (:dateFrom is null or s.datePayment >= :dateFrom)
              and (:dateTo is null or s.datePayment < :dateTo)
              and (:statusCode is null or exists (
                select h from PaymentHistory h
                where h.payment = s
                  and h.paymentStatus.code = :statusCode
                  and h.dateAdd = (
                    select max(latest.dateAdd) from PaymentHistory latest
                    where latest.payment = s
                  )
              ))
            """;

    @Query(value = """
            select s from Payment s
            left join fetch s.client c
            left join fetch c.country co
            left join fetch s.invoiceCurrency
            join fetch s.receivedCurrency
            """ + SEARCH_FILTER + " order by s.datePayment desc, s.idPayment desc",
           countQuery = """
            select count(s) from Payment s
            left join s.client c
            left join c.country co
            """ + SEARCH_FILTER)
    Page<Payment> search(
            @Param("filterClients") boolean filterClients,
            @Param("clientIds") List<Integer> clientIds,
            @Param("filterCountries") boolean filterCountries,
            @Param("countryIds") List<Integer> countryIds,
            @Param("statusCode") String statusCode,
            @Param("dateFrom") LocalDateTime dateFrom,
            @Param("dateTo") LocalDateTime dateTo,
            Pageable pageable);

    /** Loads the client, its country and the currencies in the same query (no N+1). */
    @EntityGraph(attributePaths = {"client", "client.country", "invoiceCurrency", "receivedCurrency"})
    @Query("select s from Payment s where s.idPayment = :id")
    Optional<Payment> findByIdWithRelations(@Param("id") Integer id);
}