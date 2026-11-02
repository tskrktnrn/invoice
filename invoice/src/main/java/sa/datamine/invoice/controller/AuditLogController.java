package sa.datamine.invoice.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import sa.datamine.invoice.service.AuditQueryService;

/** Audit log page. Its rows are loaded from the JSON API of AuditLogApiController. Administrators only. */
@Controller
@RequestMapping("/audit-logs")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMINISTRATOR')")
public class AuditLogController {
    private final AuditQueryService queryService;

    @GetMapping
    public String page(Model model) {
        model.addAttribute("actions", queryService.actions());
        model.addAttribute("entities", queryService.entities());
        return "audit/list";
    }
}
