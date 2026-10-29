package sa.datamine.invoice.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import sa.datamine.invoice.entity.Role;

@Repository
public interface RoleRepository extends JpaRepository<Role, Integer> {

    Optional<Role> findByCode(String code);

    /** Most privileged role first. */
    List<Role> findAllByOrderByRoleLevelDesc();
}

