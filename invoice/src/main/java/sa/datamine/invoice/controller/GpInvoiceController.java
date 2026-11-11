package sa.datamine.invoice.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.ActiveFilterDto;
import sa.datamine.invoice.dto.GpInvoiceFormDto;
import sa.datamine.invoice.entity.GpInvoice;
import sa.datamine.invoice.entity.GpInvoiceStatus;
import sa.datamine.invoice.entity.Role;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.AuditSnapshot;
import sa.datamine.invoice.service.CurrencyService;
import sa.datamine.invoice.service.GpInvoiceService;

/**
 * GP invoice list, form, validation (administrators) and deletion. Every change is written to the audit log;
 * the business rules are checked by GpInvoiceService.
 */
@Controller
@RequestMapping("/gp-invoices")
@RequiredArgsConstructor
public class GpInvoiceController {

    private static final String MODULE = "GpInvoice";

    private final GpInvoiceService gpInvoiceService;
    private final CurrencyService currencyService;
    private final AuditService auditService;

    @GetMapping
    public String list(
            @RequestParam(required = false) String reference,
            @RequestParam(required = false) Integer statusId,
            @RequestParam(defaultValue = "0") int page,
            Model model) {
        var result = gpInvoiceService.findPage(reference, statusId, page);
        List<GpInvoiceStatus> statuses = gpInvoiceService.findStatuses();

        model.addAttribute("page", result);
        model.addAttribute("gpInvoices", result.getContent());
        model.addAttribute("payments", gpInvoiceService.findPayments(result.getContent()));
        model.addAttribute("statuses", statuses);
        model.addAttribute("reference", reference);
        model.addAttribute("statusId", statusId);

        // Pager links keep every filter.
        String base = listUrl(reference, statusId);
        model.addAttribute("pageBase", base + (base.contains("?") ? "&" : "?"));

        List<ActiveFilterDto> activeFilters = new ArrayList<>();
        if (reference != null && !reference.isBlank()) {
            activeFilters.add(new ActiveFilterDto("GP ID: " + reference.trim(), listUrl(null, statusId)));
        }
        statuses.stream().filter(status -> status.getIdGpInvoiceStatus().equals(statusId)).findFirst()
                .ifPresent(status -> activeFilters.add(
                        new ActiveFilterDto("Status: " + status.getValue(), listUrl(reference, null))));
        model.addAttribute("activeFilters", activeFilters);
        return "gp-invoice/list";
    }

    @GetMapping("/new")
    public String create(Model model) {
        GpInvoiceFormDto form = new GpInvoiceFormDto();
        form.setCurrencyId(currencyService.findUsd().getIdCurrency());   // USD proposed first
        loadForm(model, form, null, 0);
        return "gp-invoice/form";
    }

    @GetMapping("/edit/{id}")
    public String edit(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "0") int historyPage,
            Model model,
            RedirectAttributes redirectAttributes) {
        try {
            GpInvoice gpInvoice = gpInvoiceService.findById(id);
            loadForm(model, gpInvoiceService.toForm(gpInvoice), gpInvoice, historyPage);
            return "gp-invoice/form";
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
            return "redirect:/gp-invoices";
        }
    }

    @PostMapping("/save")
    public String save(
            @ModelAttribute("form") GpInvoiceFormDto form,
            @AuthenticationPrincipal CustomUserDetails principal,
            Model model,
            RedirectAttributes redirectAttributes) {
        boolean creating = form.getIdGpInvoice() == null;
        try {
            GpInvoice saved;
            String message;
            if (creating) {
                saved = create(form, principal);
                message = "GP invoice " + saved.getReference() + " created: pending validation";
            } else {
                // The "before" values are read before the update: the update changes the loaded GP invoice in place.
                Map<String, Object> before = AuditSnapshot.gpInvoice(gpInvoiceService.findById(form.getIdGpInvoice()));
                saved = gpInvoiceService.update(form.getIdGpInvoice(), form, principal.getId());
                boolean backToPending = GpInvoiceStatus.VALIDATED.equals(before.get("statusCode")) && !saved.isValidated();
                String description = backToPending ? "GP invoice updated, back to pending validation" : "GP invoice updated";
                auditService.record("UPDATE", MODULE, saved.getIdGpInvoice(), description,
                        before, AuditSnapshot.gpInvoice(saved), "SUCCESS", null);
                message = "GP invoice " + saved.getReference()
                        + (backToPending ? " updated: back to pending validation" : " updated");
            }
            redirectAttributes.addFlashAttribute("success", message);
            return "redirect:/gp-invoices";
        } catch (IllegalArgumentException exception) {
            model.addAttribute("error", exception.getMessage());
            GpInvoice current = null;
            if (!creating) {
                try {
                    current = gpInvoiceService.findById(form.getIdGpInvoice());
                } catch (IllegalArgumentException notFound) {
                    redirectAttributes.addFlashAttribute("error", notFound.getMessage());
                    return "redirect:/gp-invoices";
                }
            }
            loadForm(model, form, current, 0);
            return "gp-invoice/form";
        }
    }

    /**
     * "New GP invoice" dialog of the payment view: creates the GP invoice (pending validation) and returns its id
     * and label, so that the page adds it to its list and selects it.
     */
    @PostMapping("/quick")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> quickCreate(
            @ModelAttribute GpInvoiceFormDto form,
            @AuthenticationPrincipal CustomUserDetails principal) {
        try {
            GpInvoice saved = create(form, principal);
            return ResponseEntity.ok(Map.of("id", saved.getIdGpInvoice(), "label", saved.getLabel()));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
        }
    }

    private GpInvoice create(GpInvoiceFormDto form, CustomUserDetails principal) {
        GpInvoice saved = gpInvoiceService.create(form, principal.getId());
        auditService.record("CREATE", MODULE, saved.getIdGpInvoice(), "GP invoice created",
                null, AuditSnapshot.gpInvoice(saved), "SUCCESS", null);
        return saved;
    }

    /**
     * Administrators only (also checked by the security configuration and by the service). From the GP invoice
     * links of a payment view (paymentId given), back to that view.
     */
    @PostMapping("/validate/{id}")
    public String validate(
            @PathVariable Integer id,
            @RequestParam(required = false) Integer paymentId,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes) {
        try {
            GpInvoice validated = gpInvoiceService.validate(id, principal.getId(), isAdmin(principal));
            auditService.record("VALIDATE", MODULE, id, "GP invoice validated",
                    Map.of("status", GpInvoiceStatus.PENDING_VALIDATION),
                    Map.of("status", GpInvoiceStatus.VALIDATED), "SUCCESS",
                    Map.of("reference", validated.getReference()));
            redirectAttributes.addFlashAttribute("success", "GP invoice " + validated.getReference() + " validated");
        } catch (IllegalArgumentException exception) {
            auditService.record("VALIDATE", MODULE, id, "GP invoice validation refused",
                    null, null, "FAILURE", Map.of("reason", exception.getMessage()));
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return paymentId == null ? "redirect:/gp-invoices" : "redirect:/payments/view/" + paymentId + "#gp-links";
    }

    @PostMapping("/delete/{id}")
    public String delete(
            @PathVariable Integer id,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes) {
        try {
            Map<String, Object> before = AuditSnapshot.gpInvoice(gpInvoiceService.findById(id));
            gpInvoiceService.delete(id, isAdmin(principal));
            auditService.record("DELETE", MODULE, id, "GP invoice deleted", before, null, "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "GP invoice " + before.get("reference") + " deleted");
        } catch (IllegalArgumentException exception) {
            auditService.record("DELETE", MODULE, id, "GP invoice deletion refused",
                    null, null, "FAILURE", Map.of("reason", exception.getMessage()));
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return "redirect:/gp-invoices";
    }

    /** Form, lists and, for an existing GP invoice, its payment and its status history. */
    private void loadForm(Model model, GpInvoiceFormDto form, GpInvoice gpInvoice, int historyPage) {
        model.addAttribute("form", form);
        model.addAttribute("currencies", currencyService.findAll());
        if (gpInvoice != null) {
            Integer id = gpInvoice.getIdGpInvoice();
            model.addAttribute("gpInvoice", gpInvoice);
            model.addAttribute("payment", gpInvoiceService.findPayment(id).orElse(null));
            model.addAttribute("history", gpInvoiceService.findHistoryPage(id, historyPage));
            model.addAttribute("historyBase", "/gp-invoices/edit/" + id + "?");
        }
    }

    private static boolean isAdmin(CustomUserDetails principal) {
        return Role.ADMINISTRATOR.equals(principal.getRoleCode());
    }

    /** URL of the list with the given filters (and no page number). */
    private String listUrl(String reference, Integer statusId) {
        return UriComponentsBuilder.fromPath("/gp-invoices")
                .queryParamIfPresent("reference",
                        Optional.ofNullable(reference).filter(text -> !text.isBlank()).map(String::trim))
                .queryParamIfPresent("statusId", Optional.ofNullable(statusId))
                .build().encode().toUriString();
    }
}
