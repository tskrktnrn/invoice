package sa.datamine.invoice.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import sa.datamine.invoice.entity.AuditLog;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {
    long countByStatus(String status);
    long countByTimestampBetween(LocalDateTime from, LocalDateTime to);

    @Query("select a.username, count(a) from AuditLog a where a.username is not null group by a.username order by count(a) desc")
    List<Object[]> mostActiveUsers(Pageable pageable);

    @Query("select a.action, count(a) from AuditLog a group by a.action order by count(a) desc")
    List<Object[]> mostFrequentActions(Pageable pageable);

    @Query("select distinct a.action from AuditLog a order by a.action")
    List<String> findActions();

    @Query("select distinct a.entityName from AuditLog a where a.entityName is not null order by a.entityName")
    List<String> findEntities();

    @Query("select count(a) from AuditLog a where a.timestamp between :from and :to")
    long countBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
