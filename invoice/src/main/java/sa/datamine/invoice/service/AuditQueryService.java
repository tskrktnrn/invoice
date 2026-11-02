package sa.datamine.invoice.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import sa.datamine.invoice.entity.AuditLog;
import sa.datamine.invoice.repository.AuditLogRepository;

/**
 * Reading of the audit log. The times are stored in UTC (AuditService); the dates of the filters
 * and "today" are local days, converted to UTC bounds so that they match the times shown on the page.
 */
@Service
@RequiredArgsConstructor
public class AuditQueryService {
    private final AuditLogRepository repository;

    public Page<AuditLog> search(String username, String action, String entity, String status,
                                 String ip, LocalDate from, LocalDate to, int page, int size) {
        Specification<AuditLog> specification = (root, query, cb) -> cb.conjunction();
        if (hasText(username)) specification = specification.and((r, q, cb) -> cb.like(cb.lower(r.get("username")), "%" + username.toLowerCase() + "%"));
        if (hasText(action)) specification = specification.and((r, q, cb) -> cb.equal(r.get("action"), action));
        if (hasText(entity)) specification = specification.and((r, q, cb) -> cb.equal(r.get("entityName"), entity));
        if (hasText(status)) specification = specification.and((r, q, cb) -> cb.equal(r.get("status"), status));
        if (hasText(ip)) specification = specification.and((r, q, cb) -> cb.like(r.get("ipAddress"), "%" + ip + "%"));
        if (from != null) specification = specification.and((r, q, cb) -> cb.greaterThanOrEqualTo(r.get("timestamp"), startOfDayUtc(from)));
        if (to != null) specification = specification.and((r, q, cb) -> cb.lessThan(r.get("timestamp"), startOfDayUtc(to.plusDays(1))));
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return repository.findAll(specification, PageRequest.of(safePage, safeSize,
                Sort.by(Sort.Direction.DESC, "timestamp").and(Sort.by(Sort.Direction.DESC, "id"))));
    }

    public Optional<AuditLog> findById(Long id) {
        return repository.findById(id);
    }

    public Map<String, Object> statistics() {
        LocalDate today = LocalDate.now();
        return Map.of("total", repository.count(), "successful", repository.countByStatus("SUCCESS"),
                "failed", repository.countByStatus("FAILURE"),
                "today", repository.countBetween(startOfDayUtc(today), startOfDayUtc(today.plusDays(1))),
                "mostActiveUsers", rows(repository.mostActiveUsers(PageRequest.of(0, 5))),
                "mostFrequentActions", rows(repository.mostFrequentActions(PageRequest.of(0, 5))));
    }

    public List<String> actions() { return repository.findActions(); }
    public List<String> entities() { return repository.findEntities(); }

    /** Start of a local day, as a UTC time (the zone of the stored times). */
    private static LocalDateTime startOfDayUtc(LocalDate day) {
        return day.atStartOfDay(ZoneId.systemDefault()).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private List<Map<String, Object>> rows(List<Object[]> rows) {
        return rows.stream().map(row -> Map.of("name", row[0], "count", row[1])).toList();
    }
    private boolean hasText(String value) { return value != null && !value.isBlank(); }
}
