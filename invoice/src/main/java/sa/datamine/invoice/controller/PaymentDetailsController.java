package sa.datamine.invoice.controller;

import java.util.Map;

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
import sa.datamine.invoice.dto.PaymentDetailsFormDto;
import sa.datamine.invoice.entity.PaymentDetails;
import sa.datamine.invoice.exception.GpAlreadyUsedException;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.AuditSnapshot;
import sa.datamine.invoice.service.CurrencyService;
import sa.datamine.invoice.service.PaymentDetailsService;
import sa.datamine.invoice.service.PaymentService;

/** Actions available from the payment view: GP invoices (add, update, delete) and notes. */
@Controller
@RequestMapping("/payments/view/{paymentId}")
@RequiredArgsConstructor
public class PaymentDetailsController {

    private final PaymentDetailsService detailsService;
    private final PaymentService paymentService;
    private final CurrencyService currencyService;
    private final AuditService auditService;

    @PostMapping("/details")
    public String addGp(
            @PathVariable Integer paymentId,
            @ModelAttribute("detailsForm") PaymentDetailsFormDto form,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            PaymentDetails detail = detailsService.addGp(paymentId, form, principal.getId());
            auditService.record("CREATE", "PaymentDetails", detail.getIdPaymentDetails(),
                    "GP invoice created", null, AuditSnapshot.detail(detail), "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "GP invoice created");
        } catch (GpAlreadyUsedException exception) {
            // The GP invoice belongs to another payment: warn, with a link to that payment.
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
            redirectAttributes.addFlashAttribute("errorLinkUrl", "/payments/view/" + exception.getPaymentId());
            redirectAttributes.addFlashAttribute("errorLinkLabel", "Open " + exception.getInvoiceId());
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return redirectToView(paymentId);
    }

    @GetMapping("/details/{detailId}/edit")
    public String editGp(
            @PathVariable Integer paymentId,
            @PathVariable Integer detailId,
            Model model,
            RedirectAttributes redirectAttributes
    ) {
        try {
            PaymentDetails detail = detailsService.findDetailInGroup(paymentId, detailId);

            PaymentDetailsFormDto form = new PaymentDetailsFormDto();
            form.setGpId(detail.getGpId());
            form.setAmount(detail.getAmount());
            form.setCurrencyId(detail.getCurrency().getIdCurrency());

            model.addAttribute("payment", paymentService.findById(paymentId));
            model.addAttribute("detail", detail);
            model.addAttribute("currencies", currencyService.findAll());
            model.addAttribute("detailsForm", form);
            return "payment/gp-form";
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
            return redirectToView(paymentId);
        }
    }

    @PostMapping("/details/{detailId}/update")
    public String updateGp(
            @PathVariable Integer paymentId,
            @PathVariable Integer detailId,
            @ModelAttribute PaymentDetailsFormDto form,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            // The "before" values are read before the update: the update changes the loaded GP invoice in place.
            Map<String, Object> before = AuditSnapshot.detail(detailsService.findDetailInGroup(paymentId, detailId));
            detailsService.updateGp(paymentId, detailId, form, principal.getId());
            Map<String, Object> after = AuditSnapshot.detail(detailsService.findDetailInGroup(paymentId, detailId));
            auditService.record("UPDATE", "PaymentDetails", detailId, "GP invoice updated",
                    before, after, "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "GP invoice updated");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return redirectToView(paymentId);
    }

    @PostMapping("/details/{detailId}/delete")
    public String deleteDetail(
            @PathVariable Integer paymentId,
            @PathVariable Integer detailId,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            Map<String, Object> before = AuditSnapshot.detail(detailsService.findDetailInGroup(paymentId, detailId));
            detailsService.deleteDetail(paymentId, detailId, principal.getId());
            auditService.record("DELETE", "PaymentDetails", detailId, "GP invoice deleted",
                    before, null, "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "GP invoice deleted");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return redirectToView(paymentId);
    }

    @PostMapping("/notes")
    public String addNote(
            @PathVariable Integer paymentId,
            @RequestParam String note,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes
    ) {
        try {
            detailsService.addNote(paymentId, note, principal.getId());
            // The record is the payment (its id), so the module is Payment.
            auditService.record("UPDATE", "Payment", paymentId, "Note created",
                    null, Map.of("note", note), "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "Note created");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return redirectToView(paymentId);
    }

    private String redirectToView(Integer paymentId) {
        return "redirect:/payments/view/" + paymentId;
    }
}
