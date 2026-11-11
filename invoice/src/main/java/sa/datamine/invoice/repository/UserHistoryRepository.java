package sa.datamine.invoice.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import sa.datamine.invoice.entity.UserHistory;

public interface UserHistoryRepository extends JpaRepository<UserHistory, Integer> {

    /** History of one user, newest first, with the status and the author loaded in the same query. */
    @EntityGraph(attributePaths = {"userStatus", "changedBy"})
    Page<UserHistory> findByUser_IdUserOrderByDateAddDescIdUserHistoryDesc(Integer idUser, Pageable pageable);
}
