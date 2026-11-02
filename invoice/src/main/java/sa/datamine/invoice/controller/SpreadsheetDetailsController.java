package sa.datamine.invoice.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.SpreadsheetDetailsFormDto;
import sa.datamine.invoice.entity.SpreadsheetDetails;
import sa.datamine.invoice.exception.GpAlreadyUsedException;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.CurrencyService;
import sa.datamine.invoice.service.SpreadsheetDetailsService;
import sa.datamine.invoice.service.SpreadsheetService;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.AuditSnapshot;

/** Actions available from the spreadsheet view: GP invoices (add, update, delete) and notes. */
@Controller
@RequestMapping("/spreadsheets/view/{spreadsheetId}")
@RequiredArgsConstructor
public class SpreadsheetDetailsController {

    private final SpreadsheetDetailsService detailsService;
    private final SpreadsheetService spreadsheetService;
    private final CurrencyService currencyService;
    private final AuditService auditService;

    @PostMapping("/details")
    public String addGp(
            @PathVariable Integer spreadsheetId,
            @ModelAttribute("detailsForm") SpreadsheetDetailsFormDto form,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            SpreadsheetDetails detail = detailsService.addGp(spreadsheetId, form, principal.getId());
            auditService.record("CREATE", "SpreadsheetDetails", detail.getIdSpreadsheetDetails(),
                    "GP invoice link created", null, AuditSnapshot.detail(detail), "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "GP invoice " + form.getGpId().trim() + " added");
            detailsService.addGp(spreadsheetId, form, principal.getId());
            redirectAttributes.addFlashAttribute("success", "GP invoice created");
        } catch (GpAlreadyUsedException exception) {
            // The GP invoice belongs to another spreadsheet: warn, with a link to that spreadsheet.
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
            redirectAttributes.addFlashAttribute("errorLinkUrl", "/spreadsheets/view/" + exception.getSpreadsheetId());
            redirectAttributes.addFlashAttribute("errorLinkLabel", "Open " + exception.getInvoiceId());
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return redirectToView(spreadsheetId);
    }

    @GetMapping("/details/{detailId}/edit")
    public String editGp(
            @PathVariable Integer spreadsheetId,
            @PathVariable Integer detailId,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        try {
            SpreadsheetDetails detail = detailsService.findDetailInGroup(spreadsheetId, detailId);

            SpreadsheetDetailsFormDto form = new SpreadsheetDetailsFormDto();
            form.setGpId(detail.getGpId());
            form.setAmount(detail.getAmount());
            form.setCurrencyId(detail.getCurrency().getIdCurrency());

            model.addAttribute("spreadsheet", spreadsheetService.findById(spreadsheetId));
            model.addAttribute("detail", detail);
            model.addAttribute("currencies", currencyService.findAll());
            model.addAttribute("detailsForm", form);
            return "spreadsheet/gp-form";
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
            return redirectToView(spreadsheetId);
        }
    }

    @PostMapping("/details/{detailId}/update")
    public String updateGp(
            @PathVariable Integer spreadsheetId,
            @PathVariable Integer detailId,
            @ModelAttribute SpreadsheetDetailsFormDto form,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            SpreadsheetDetails old = detailsService.findDetailInGroup(spreadsheetId, detailId);
            detailsService.updateGp(spreadsheetId, detailId, form, principal.getId());
            SpreadsheetDetails updated = detailsService.findDetailInGroup(spreadsheetId, detailId);
            auditService.record("UPDATE", "SpreadsheetDetails", detailId, "GP invoice link updated",
                    AuditSnapshot.detail(old), AuditSnapshot.detail(updated), "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "GP invoice " + form.getGpId() + " updated");
            redirectAttributes.addFlashAttribute("success", "GP invoice updated");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return redirectToView(spreadsheetId);
    }

    @PostMapping("/details/{detailId}/delete")
    public String deleteDetail(
            @PathVariable Integer spreadsheetId,
            @PathVariable Integer detailId,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            SpreadsheetDetails old = detailsService.findDetailInGroup(spreadsheetId, detailId);
            detailsService.deleteDetail(spreadsheetId, detailId, principal.getId());
            auditService.record("DELETE", "SpreadsheetDetails", detailId, "GP invoice link deleted",
                    AuditSnapshot.detail(old), null, "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "GP link deleted");
            redirectAttributes.addFlashAttribute("success", "GP invoice deleted");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return redirectToView(spreadsheetId);
    }

    @PostMapping("/notes")
    public String addNote(
            @PathVariable Integer spreadsheetId,
            @RequestParam String note,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            detailsService.addNote(spreadsheetId, note, principal.getId());
            auditService.record("UPDATE", "SpreadsheetHistory", spreadsheetId, "Spreadsheet note added",
                    null, java.util.Map.of("note", note), "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "Note added");
            redirectAttributes.addFlashAttribute("success", "Note created");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return redirectToView(spreadsheetId);
    }

    private String redirectToView(Integer spreadsheetId) {
        return "redirect:/spreadsheets/view/" + spreadsheetId;
    }
}
