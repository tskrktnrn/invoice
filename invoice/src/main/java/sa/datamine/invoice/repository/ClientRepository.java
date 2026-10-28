package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.Client;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ClientRepository extends JpaRepository<Client, Integer> {

    List<Client> findByCountry_IdCountry(Integer idCountry);

    List<Client> findByNameContainingIgnoreCase(String name);

    /** One page of clients (country loaded in the same query), alphabetical. */
    @EntityGraph(attributePaths = "country")
    Page<Client> findByNameContainingIgnoreCaseOrderByNameAsc(String name, Pageable pageable);
}