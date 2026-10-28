package sa.datamine.invoice.repository;

import sa.datamine.invoice.entity.AppUser;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AppUserRepository extends JpaRepository<AppUser, Integer> {

    Optional<AppUser> findByEmail(String email);

    Optional<AppUser> findFirstByOrderByIdUserAsc();

    boolean existsByEmail(String email);
}