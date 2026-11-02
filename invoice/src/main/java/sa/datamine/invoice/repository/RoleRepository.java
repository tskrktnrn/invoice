package sa.datamine.invoice.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import sa.datamine.invoice.entity.Role;

@Repository
public interface RoleRepository extends JpaRepository<Role, Integer> {

    Optional<Role> findByCode(String code);

    /**
     * Most privileged role first. Written as a query because the entity field is called role_level:
     * in a derived method name, Spring Data reads an underscore as a path separator.
     */
    @Query("select r from Role r order by r.role_level desc")
    List<Role> findAllByOrderByRoleLevelDesc();
}

