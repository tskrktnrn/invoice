package sa.datamine.invoice.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import sa.datamine.invoice.entity.AuditLog;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {
    long countByStatus(String status);

    @Query("select distinct a.action from AuditLog a order by a.action")
    List<String> findActions();

    @Query("select distinct a.entityName from AuditLog a where a.entityName is not null order by a.entityName")
    List<String> findEntities();

    /** Rows from {@code from} included to {@code to} excluded. */
    @Query("select count(a) from AuditLog a where a.timestamp >= :from and a.timestamp < :to")
    long countBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
