package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.Client;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ClientRepository extends JpaRepository<Client, Integer> {

    List<Client> findByCountry_IdCountry(Integer idCountry);

    List<Client> findByNameContainingIgnoreCase(String name);
}