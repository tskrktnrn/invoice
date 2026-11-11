package sa.datamine.invoice.controller;

import java.util.List;
import java.util.Map;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.PaymentGroupDto;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.PaymentLinkService;

/** Linking payments (payment list, after a confirmation) and unlinking them (payment view). Written to the audit log. */
@Controller
@RequestMapping("/payments")
@RequiredArgsConstructor
public class PaymentLinkController {

    private final PaymentLinkService linkService;
    private final AuditService auditService;

    /** Content of the confirmation dialog of the payment list: the group the chosen payments will make. */
    @GetMapping("/link/preview")
    public String preview(@RequestParam(required = false) List<Integer> ids, Model model) {
        model.addAttribute("plan", linkService.plan(ids == null ? List.of() : ids));
        return "payment/link-preview";
    }

    @PostMapping("/link")
    public String link(
            @RequestParam(required = false) List<Integer> ids,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes) {
        try {
            PaymentGroupDto group = linkService.link(ids == null ? List.of() : ids, principal.getId());
            auditService.record("LINK", "Payment", group.getIdLink(), "Payments linked",
                    null, Map.of("payments", paymentIds(group)), "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success",
                    group.getPayments().size() + " payments linked: " + group.getLabels());
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return "redirect:/payments";
    }

    @PostMapping("/view/{id}/unlink")
    public String unlink(
            @PathVariable Integer id,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes) {
        try {
            PaymentGroupDto group = linkService.unlink(id, principal.getId());
            auditService.record("UNLINK", "Payment", id, "Payment unlinked",
                    Map.of("payments", paymentIds(group)), null, "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", "Payment unlinked");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return "redirect:/payments/view/" + id;
    }

    @PostMapping("/view/{id}/unlink-all")
    public String unlinkAll(
            @PathVariable Integer id,
            @AuthenticationPrincipal CustomUserDetails principal,
            RedirectAttributes redirectAttributes) {
        try {
            PaymentGroupDto group = linkService.unlinkAll(id, principal.getId());
            auditService.record("UNLINK", "Payment", group.getIdLink(), "Linked payments all unlinked",
                    Map.of("payments", paymentIds(group)), null, "SUCCESS", null);
            redirectAttributes.addFlashAttribute("success", group.getPayments().size() + " payments unlinked");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return "redirect:/payments/view/" + id;
    }

    private static List<Integer> paymentIds(PaymentGroupDto group) {
        return group.getPayments().stream().map(Payment::getIdPayment).toList();
    }
}
