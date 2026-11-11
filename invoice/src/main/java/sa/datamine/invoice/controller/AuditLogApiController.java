package sa.datamine.invoice.controller;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.AuditLog;
import sa.datamine.invoice.service.AuditQueryService;

/** JSON API of the audit log page (search, statistics, details). Administrators only. */
@RestController
@RequestMapping("/api/audit-logs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMINISTRATOR')")
public class AuditLogApiController {
    private final AuditQueryService queryService;

    /** One page of rows: only the columns of the list (the values and the browser come with the details). */
    @GetMapping
    public Page<Map<String, Object>> search(@RequestParam(required = false) String username,
            @RequestParam(required = false) String action, @RequestParam(required = false) String entity,
            @RequestParam(required = false) String status, @RequestParam(required = false) String ip,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return queryService.search(username, action, entity, status, ip, from, to, page, size)
                .map(AuditLogApiController::row);
    }

    @GetMapping("/statistics")
    public Map<String, Object> statistics() {
        return queryService.statistics();
    }

    @GetMapping("/{id}")
    public ResponseEntity<AuditLog> detail(@PathVariable Long id) {
        return queryService.findById(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static Map<String, Object> row(AuditLog log) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", log.getId());
        row.put("timestamp", log.getTimestamp());
        row.put("username", log.getUsername());
        row.put("ipAddress", log.getIpAddress());
        row.put("action", log.getAction());
        row.put("entityName", log.getEntityName());
        row.put("entityId", log.getEntityId());
        row.put("description", log.getDescription());
        row.put("status", log.getStatus());
        return row;
    }
}
