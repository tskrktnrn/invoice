package sa.datamine.invoice.controller;

import java.util.Map;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AppUserService;
import sa.datamine.invoice.service.AuditService;

/**
 * Login page, and "Change my password" for every logged-in user. Accounts are created by an administrator
 * in the Users screen, not here.
 */
@Controller
@RequiredArgsConstructor
public class AuthController {

    private final AppUserService appUserService;
    private final AuditService auditService;

    @GetMapping("/login")
    public String login(@AuthenticationPrincipal CustomUserDetails principal) {
        return principal != null ? "redirect:/dashboard" : "auth/login";
    }

    @GetMapping("/account/password")
    public String passwordForm() {
        return "auth/password";
    }

    /** The passwords are never sent back to the page, nor written to the audit log. */
    @PostMapping("/account/password")
    public String changePassword(
            @RequestParam String currentPassword,
            @RequestParam String newPassword,
            @RequestParam String confirmPassword,
            @AuthenticationPrincipal CustomUserDetails principal,
            Model model,
            RedirectAttributes redirectAttributes) {
        try {
            appUserService.changePassword(principal.getId(), currentPassword, newPassword, confirmPassword);
            auditService.record("UPDATE", "AppUser", principal.getId(), "Password changed", null, null, "SUCCESS", null);
            Flash.success(redirectAttributes, "Password changed.");
            return "redirect:/account/password";
        } catch (BusinessException exception) {
            auditService.record("UPDATE", "AppUser", principal.getId(), "Password change refused", null, null,
                    "FAILURE", Map.of("reason", exception.getMessage()));
            Flash.error(model, exception.getMessage());
            return "auth/password";
        }
    }
}
