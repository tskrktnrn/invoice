package sa.datamine.invoice.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import sa.datamine.invoice.entity.Client;

public interface ClientRepository extends JpaRepository<Client, Integer> {

    /**
     * Key of a row of the client list: a client alone is its own row (its id), the clients linked together make one
     * row (minus their link id, so that both kinds of keys never meet).
     */
    String ROW_KEY = "coalesce(-c.idLink, c.idClient)";

    /**
     * Net amount of the client c in the currency cur, as the Net Amount of GP: the GP invoices linked to its payments
     * (debits) minus the amounts received on its payments (credits). Same rule as ClientBalanceService.
     */
    String NET = "(coalesce((select sum(d2.gpInvoice.amount) from PaymentDetails d2"
            + " where d2.payment.client = c and d2.gpInvoice.currency = cur), 0)"
            + " - coalesce((select sum(p2.receivedAmount) from Payment p2"
            + " where p2.client = c and p2.receivedCurrency = cur), 0))";

    /**
     * Filter of the client list: no pattern = every client; otherwise a client matches when its name
     * OR its CID matches (a null pattern, from an empty search bar, never matches).
     * The country (null = any country) applies on top, then the net amount (null = no bound): a client matches when
     * its net amount in one of its currencies (received or of its GP invoices) is within the bounds; a client with
     * no payment and no GP invoice has no net amount and never matches. Patterns come from PageSupport.containsPattern.
     */
    String SEARCH_FILTER = " where ((:namePattern is null and :cidPattern is null)"
            + " or lower(c.name) like :namePattern escape '!'"
            + " or lower(c.cid) like :cidPattern escape '!')"
            + " and (:countryId is null or c.country.idCountry = :countryId)"
            + " and ((:minNet is null and :maxNet is null) or exists ("
            + "select cur from Currency cur"
            + " where (exists (select p from Payment p where p.client = c and p.receivedCurrency = cur)"
            + " or exists (select d from PaymentDetails d where d.payment.client = c and d.gpInvoice.currency = cur))"
            + " and (:minNet is null or " + NET + " >= :minNet)"
            + " and (:maxNet is null or " + NET + " <= :maxNet))) ";

    /**
     * One page of rows of the client list: a row (a client alone or a group of linked clients) is shown when one of
     * its clients matches the search. Alphabetical, a group by its first client.
     */
    @Query(value = "select " + ROW_KEY + " from Client c " + SEARCH_FILTER
            + " group by " + ROW_KEY + " order by min(c.name), min(c.idClient)",
           countQuery = "select count(distinct " + ROW_KEY + ") from Client c " + SEARCH_FILTER)
    Page<Integer> searchRowKeys(
            @Param("namePattern") String namePattern,
            @Param("cidPattern") String cidPattern,
            @Param("countryId") Integer countryId,
            @Param("minNet") BigDecimal minNet,
            @Param("maxNet") BigDecimal maxNet,
            Pageable pageable);

    /** Every client of the given rows (all the clients of a group), country loaded (if any), alphabetical. */
    @Query("select c from Client c left join fetch c.country where " + ROW_KEY + " in :keys order by c.name, c.idClient")
    List<Client> findByRowKeys(@Param("keys") Collection<Integer> keys);

    /** The clients linked together, alphabetical. */
    @EntityGraph(attributePaths = "country")
    List<Client> findByIdLinkOrderByNameAscIdClientAsc(Integer idLink);

    /** The given clients with their country (the link confirmation shows it). */
    @EntityGraph(attributePaths = "country")
    List<Client> findByIdClientIn(Collection<Integer> idClients);

    /** The client that has this CID, whatever its case (the unique index ignores the case too). */
    Optional<Client> findFirstByCidIgnoreCase(String cid);

    /** Link id of a new group of linked clients. */
    @Query(value = "SELECT NEXT VALUE FOR dbo.seq_client_id_link", nativeQuery = true)
    Integer nextLinkId();
}
