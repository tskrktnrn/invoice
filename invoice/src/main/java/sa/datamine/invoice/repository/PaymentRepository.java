package sa.datamine.invoice.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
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

    /** Payments dated in [from, to): the period of the dashboard (alias s). */
    String IN_PERIOD = " s.datePayment >= :from and s.datePayment < :to ";

    /** Payments dated in [from, to) and the payments linked to them (the whole group), alias s: the Excel report. */
    String GROUP_IN_PERIOD = "(" + IN_PERIOD + "or s.idLink in (select p.idLink from Payment p"
            + " where p.datePayment >= :from and p.datePayment < :to))";

    /**
     * Condition on a payment s: its current status is :statusCode (latest history entry); a payment without history
     * is NOT MATCHED.
     */
    String CURRENT_STATUS_IS = """
            (exists (select h from PaymentHistory h
                     where h.payment = s and h.paymentStatus.code = :statusCode and
            """ + PaymentHistoryRepository.LATEST + """
                    )
             or (:statusCode = 'NOT MATCHED'
                 and not exists (select h from PaymentHistory h where h.payment = s)))
            """;

    /**
     * Shared filter of the payment list. The client and country lists are only applied when their
     * flag is true (an empty IN list is not valid SQL, so callers pass a dummy id when the flag is false).
     * A chosen client also brings the payments of the clients linked with it.
     * The status is the current one (latest history entry); a payment without history is NOT MATCHED.
     */
    String SEARCH_FILTER = """
            where (:filterClients = false or c.idClient in :clientIds
                   or c.idLink in (select k.idLink from Client k where k.idClient in :clientIds))
              and (:filterCountries = false or co.idCountry in :countryIds)
              and (:currencyId is null or s.receivedCurrency.idCurrency = :currencyId)
              and (:withoutClient = false or s.client is null)
              and (:withoutInvoice = false or s.invoiceAmount is null)
              and (:linked = false or s.idLink is not null)
              and (:dateFrom is null or s.datePayment >= :dateFrom)
              and (:dateTo is null or s.datePayment < :dateTo)
              and (:statusCode is null or """ + CURRENT_STATUS_IS + """
                  )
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
            @Param("currencyId") Integer currencyId,
            @Param("statusCode") String statusCode,
            @Param("withoutClient") boolean withoutClient,
            @Param("withoutInvoice") boolean withoutInvoice,
            @Param("linked") boolean linked,
            @Param("dateFrom") LocalDateTime dateFrom,
            @Param("dateTo") LocalDateTime dateTo,
            Pageable pageable);

    /** The payments of the Excel report, oldest first, with what it shows. */
    @Query("select s from Payment s left join fetch s.client c left join fetch c.country"
            + " left join fetch s.invoiceCurrency where " + GROUP_IN_PERIOD + " order by s.datePayment, s.idPayment")
    List<Payment> findForReport(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Every payment of the given rows (all the payments of a group), with what the list shows. */
    @Query("select s from Payment s left join fetch s.client c left join fetch c.country"
            + " left join fetch s.invoiceCurrency join fetch s.receivedCurrency"
            + " where " + ROW_KEY + " in :keys order by s.datePayment, s.idPayment")
    List<Payment> findByRowKeys(@Param("keys") Collection<Integer> keys);

    /** The payments linked together, by payment date. */
    @EntityGraph(attributePaths = {"client", "client.country", "invoiceCurrency", "receivedCurrency"})
    List<Payment> findByIdLinkOrderByDatePaymentAscIdPaymentAsc(Integer idLink);

    /** A payment with its client, the client's country and the currencies (one query). */
    @EntityGraph(attributePaths = {"client", "client.country", "invoiceCurrency", "receivedCurrency"})
    Optional<Payment> findWithRelationsByIdPayment(Integer idPayment);

    /** Link id of a new group of linked payments. */
    @Query(value = "SELECT NEXT VALUE FOR dbo.seq_id_link", nativeQuery = true)
    Integer nextLinkId();

    // ---------- Dashboard: aggregates of the payments dated in [from, to), computed by the database

    interface CurrencyTotal {
        String getCode();

        long getPayments();

        BigDecimal getAmount();
    }

    /** An amount of one currency (its code). */
    interface CurrencyAmount {
        String getCode();

        BigDecimal getAmount();
    }

    interface DayCount {
        LocalDate getDay();

        long getPayments();
    }

    /** A total of one client in one currency. */
    interface ClientCurrencyTotal {
        Integer getIdClient();

        String getCode();

        BigDecimal getAmount();
    }

    /** The amounts received on the payments of each client, per received currency, whatever their date. */
    @Query("select c.idClient as idClient, cur.code as code, sum(s.receivedAmount) as amount from Payment s"
            + " join s.client c join s.receivedCurrency cur where c.idClient in :clientIds group by c.idClient, cur.code")
    List<ClientCurrencyTotal> sumReceivedByClient(@Param("clientIds") Collection<Integer> clientIds);

    interface ClientCount {
        Integer getIdClient();

        String getName();

        long getPayments();
    }

    /** Number of payments and amount received per received currency. */
    @Query("select s.receivedCurrency.code as code, count(s) as payments, sum(s.receivedAmount) as amount"
            + " from Payment s where" + IN_PERIOD + "group by s.receivedCurrency.code")
    List<CurrencyTotal> sumReceivedByCurrency(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Number of payments per day (days without payment have no row). */
    @Query("select cast(s.datePayment as LocalDate) as day, count(s) as payments from Payment s where" + IN_PERIOD
            + "group by cast(s.datePayment as LocalDate)")
    List<DayCount> countByDay(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Clients by number of payments, most first (the page gives how many). */
    @Query("select c.idClient as idClient, c.name as name, count(s) as payments from Payment s join s.client c where"
            + IN_PERIOD + "group by c.idClient, c.name order by count(s) desc, c.name")
    List<ClientCount> countByClient(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to, Pageable top);

    /** Date of the oldest payment; null when there is none. */
    @Query("select min(s.datePayment) from Payment s")
    LocalDateTime findFirstPaymentDate();

    /** Date of the newest payment; null when there is none. */
    @Query("select max(s.datePayment) from Payment s")
    LocalDateTime findLastPaymentDate();

    @Query("select count(distinct s.client) from Payment s where" + IN_PERIOD)
    long countClients(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("select count(s) from Payment s where s.client is null and" + IN_PERIOD)
    long countWithoutClient(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Query("select count(s) from Payment s where s.invoiceAmount is null and" + IN_PERIOD)
    long countWithoutInvoiceAmount(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Total of the invoice amounts given, per invoice currency. */
    @Query("select s.invoiceCurrency.code as code, sum(s.invoiceAmount) as amount from Payment s"
            + " where s.invoiceAmount is not null and" + IN_PERIOD + "group by s.invoiceCurrency.code")
    List<CurrencyAmount> sumInvoiceAmountsByCurrency(@Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);
}
