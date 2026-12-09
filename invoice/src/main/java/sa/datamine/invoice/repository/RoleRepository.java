package sa.datamine.invoice.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import sa.datamine.invoice.entity.Role;

public interface RoleRepository extends JpaRepository<Role, Integer> {

    Optional<Role> findByCode(String code);
}

