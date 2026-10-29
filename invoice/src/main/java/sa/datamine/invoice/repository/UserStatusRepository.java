package sa.datamine.invoice.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import sa.datamine.invoice.entity.UserStatus;

@Repository
public interface UserStatusRepository extends JpaRepository<UserStatus, Integer> {

    Optional<UserStatus> findByCode(String code);

    /** In the order of the table: Active first. */
    List<UserStatus> findAllByOrderByIdUserStatusAsc();
}
