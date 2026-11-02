package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.AppUser;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AppUserRepository extends JpaRepository<AppUser, Integer> {

    @EntityGraph(attributePaths = {"role", "userStatus"})
    Optional<AppUser> findByEmail(String email);

    Optional<AppUser> findFirstByOrderByIdUserAsc();

    boolean existsByEmail(String email);

    /** Another user (not this one) already uses the email. */
    boolean existsByEmailAndIdUserNot(String email, Integer idUser);

    /** A user with the role loaded in the same query, for the edit form. */
    @EntityGraph(attributePaths = {"role", "userStatus"})
    Optional<AppUser> findWithRoleByIdUser(Integer idUser);

    /** One page of users whose name or email contains the text, alphabetical, role loaded in the same query. */
    @EntityGraph(attributePaths = {"role", "userStatus"})
    Page<AppUser> findByNameContainingIgnoreCaseOrEmailContainingIgnoreCaseOrderByNameAsc(
            String name, String email, Pageable pageable);
}
