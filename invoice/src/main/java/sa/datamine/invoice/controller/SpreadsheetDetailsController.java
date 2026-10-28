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
import sa.datamine.invoice.dto.GpImpactDto;
import sa.datamine.invoice.dto.SpreadsheetDetailsFormDto;
import sa.datamine.invoice.dto.SpreadsheetLinkFormDto;
import sa.datamine.invoice.entity.SpreadsheetDetails;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.CurrencyService;
import sa.datamine.invoice.service.SpreadsheetDetailsService;
import sa.datamine.invoice.service.SpreadsheetService;

/** Actions available from the spreadsheet view: GP links, linked spreadsheets and notes. */
@Controller
@RequestMapping("/spreadsheets/view/{spreadsheetId}")
@RequiredArgsConstructor
public class SpreadsheetDetailsController {

    private final SpreadsheetDetailsService detailsService;
    private final SpreadsheetService spreadsheetService;
    private final CurrencyService currencyService;

    @PostMapping("/details")
    public String addGp(
            @PathVariable Integer spreadsheetId,
            @ModelAttribute("detailsForm") SpreadsheetDetailsFormDto form,
            @AuthenticationPrincipal CustomUserDetails principal,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        try {
            if (!form.isConfirmed()) {
                GpImpactDto impact = detailsService.previewGpChange(spreadsheetId, form);
                if (impact != null) {
                    model.addAttribute("spreadsheet", spreadsheetService.findById(spreadsheetId));
                    model.addAttribute("impact", impact);
                    return "spreadsheet/gp-confirm";
                }
            }
            detailsService.addGp(spreadsheetId, form, principal.getId());
            redirectAttributes.addFlashAttribute("success", "GP invoice " + form.getGpId().trim() + " linked");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return redirectToView(spreadsheetId);
    }

    @PostMapping("/links")
    public String linkSpreadsheet(
            @PathVariable Integer spreadsheetId,
            @ModelAttribute SpreadsheetLinkFormDto form,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            SpreadsheetDetails detail = detailsService.linkSpreadsheet(spreadsheetId, form, principal.getId());
            redirectAttributes.addFlashAttribute("success",
                    "Spreadsheet " + detail.getSpreadsheet().getInvoiceId() + " linked to GP invoice " + detail.getGpId());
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
            model.addAttribute("gpLinks", detailsService.findGpLinks(detail.getGpId()));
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
            detailsService.updateGp(spreadsheetId, detailId, form, principal.getId());
            redirectAttributes.addFlashAttribute("success", "GP invoice " + form.getGpId() + " updated");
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
            detailsService.deleteDetail(spreadsheetId, detailId, principal.getId());
            redirectAttributes.addFlashAttribute("success", "GP link deleted");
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
            redirectAttributes.addFlashAttribute("success", "Note added");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return redirectToView(spreadsheetId);
    }

    private String redirectToView(Integer spreadsheetId) {
        return "redirect:/spreadsheets/view/" + spreadsheetId;
    }
}
