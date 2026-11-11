package sa.datamine.invoice.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import sa.datamine.invoice.entity.Country;

public interface CountryRepository extends JpaRepository<Country, Integer> {

    List<Country> findAllByOrderByNameAsc();
}
