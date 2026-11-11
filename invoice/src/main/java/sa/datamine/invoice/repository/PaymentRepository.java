package sa.datamine.invoice.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import sa.datamine.invoice.entity.Payment;

public interface PaymentRepository extends JpaRepository<Payment, Integer> {

    /**
     * Key of a row of the payment list: a payment alone is its own row (its id), the payments linked together
     * make one row (minus their link id, so that both kinds of keys never meet).
     */
    String ROW_KEY = "coalesce(-s.idLink, s.idPayment)";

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

    /**
     * One page of rows of the payment list: a row (a payment alone or a group of linked payments) is shown when
     * one of its payments matches the filters. Newest first, a group by its first payment date.
     */
    @Query(value = "select " + ROW_KEY + " from Payment s left join s.client c left join c.country co "
            + SEARCH_FILTER + " group by " + ROW_KEY + " order by min(s.datePayment) desc, min(s.idPayment) desc",
           countQuery = "select count(distinct " + ROW_KEY + ") from Payment s left join s.client c left join c.country co "
            + SEARCH_FILTER)
    Page<Integer> searchRowKeys(
            @Param("filterClients") boolean filterClients,
            @Param("clientIds") List<Integer> clientIds,
            @Param("filterCountries") boolean filterCountries,
            @Param("countryIds") List<Integer> countryIds,
            @Param("statusCode") String statusCode,
            @Param("dateFrom") LocalDateTime dateFrom,
            @Param("dateTo") LocalDateTime dateTo,
            Pageable pageable);

    /** Every payment of the given rows (all the payments of a group), with what the list shows. */
    @Query("select s from Payment s left join fetch s.client c left join fetch c.country"
            + " left join fetch s.invoiceCurrency join fetch s.receivedCurrency"
            + " where " + ROW_KEY + " in :keys order by s.datePayment, s.idPayment")
    List<Payment> findByRowKeys(@Param("keys") Collection<Integer> keys);

    /** The payments linked together, by payment date. */
    @EntityGraph(attributePaths = {"client", "client.country", "invoiceCurrency", "receivedCurrency"})
    List<Payment> findByIdLinkOrderByDatePaymentAscIdPaymentAsc(Integer idLink);

    /** Loads the client, its country and the currencies in the same query (no N+1). */
    @EntityGraph(attributePaths = {"client", "client.country", "invoiceCurrency", "receivedCurrency"})
    @Query("select s from Payment s where s.idPayment = :id")
    Optional<Payment> findByIdWithRelations(@Param("id") Integer id);

    /** Link id of a new group of linked payments. */
    @Query(value = "SELECT NEXT VALUE FOR dbo.seq_id_link", nativeQuery = true)
    Integer nextLinkId();
}
