package sa.datamine.invoice.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import sa.datamine.invoice.entity.UserHistory;

@Repository
public interface UserHistoryRepository extends JpaRepository<UserHistory, Integer> {

    /** History of one user, newest first, with the status and the author loaded in the same query. */
    @EntityGraph(attributePaths = {"userStatus", "changedBy"})
    Page<UserHistory> findByUser_IdUserOrderByDateAddDescIdUserHistoryDesc(Integer idUser, Pageable pageable);

    /** The history of a user that is deleted goes with it. */
    void deleteByUser_IdUser(Integer idUser);

    /** Entries written by a user that is deleted keep their text but lose their author. */
    @Modifying
    @Query("update UserHistory h set h.changedBy = null where h.changedBy.idUser = :idUser")
    int clearChangedBy(@Param("idUser") Integer idUser);
}
