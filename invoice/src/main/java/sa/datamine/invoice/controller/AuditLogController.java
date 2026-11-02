package sa.datamine.invoice.controller;

import java.time.LocalDate;

import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import sa.datamine.invoice.entity.AuditLog;
import sa.datamine.invoice.repository.AuditLogRepository;
import sa.datamine.invoice.service.AuditQueryService;

@Controller
@RequestMapping("/audit-logs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMINISTRATOR')")
public class AuditLogController {
    private final AuditQueryService queryService;
    private final AuditLogRepository repository;

    @GetMapping
    public String page(Model model) {
        model.addAttribute("actions", queryService.actions());
        model.addAttribute("entities", queryService.entities());
        return "audit/list";
    }

    @GetMapping("/api")
    public ResponseEntity<?> search(@RequestParam(required = false) String username,
            @RequestParam(required = false) String action, @RequestParam(required = false) String entity,
            @RequestParam(required = false) String status, @RequestParam(required = false) String ip,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(queryService.search(username, action, entity, status, ip, from, to, page, size));
    }

    @GetMapping("/api/statistics")
    public ResponseEntity<?> statistics() { return ResponseEntity.ok(queryService.statistics()); }

    @GetMapping("/api/actions")
    public ResponseEntity<?> actions() { return ResponseEntity.ok(queryService.actions()); }

    @GetMapping("/api/entities")
    public ResponseEntity<?> entities() { return ResponseEntity.ok(queryService.entities()); }

    @GetMapping("/api/{id}")
    public ResponseEntity<AuditLog> detail(@PathVariable Long id) {
        return repository.findById(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }
}
