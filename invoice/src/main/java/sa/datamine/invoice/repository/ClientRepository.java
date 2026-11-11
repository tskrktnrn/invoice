package sa.datamine.invoice.repository;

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
     * Filter of the client list: no pattern = every client; otherwise a client matches when its name
     * OR its account number matches (a null pattern, from an empty search bar, never matches).
     * The country (null = any country) applies on top. Patterns come from PageSupport.containsPattern.
     */
    String SEARCH_FILTER = """
            where ((:namePattern is null and :accountPattern is null)
                   or lower(c.name) like :namePattern escape '!'
                   or lower(c.accountNumber) like :accountPattern escape '!')
              and (:countryId is null or c.country.idCountry = :countryId)
            """;

    /** One page of the clients that match the search (country loaded in the same query), alphabetical. */
    @EntityGraph(attributePaths = "country")
    @Query(value = "select c from Client c " + SEARCH_FILTER + " order by c.name asc",
           countQuery = "select count(c) from Client c " + SEARCH_FILTER)
    Page<Client> search(
            @Param("namePattern") String namePattern,
            @Param("accountPattern") String accountPattern,
            @Param("countryId") Integer countryId,
            Pageable pageable);

    /** The client that has this account number, whatever its case (the unique index ignores the case too). */
    Optional<Client> findFirstByAccountNumberIgnoreCase(String accountNumber);
}
