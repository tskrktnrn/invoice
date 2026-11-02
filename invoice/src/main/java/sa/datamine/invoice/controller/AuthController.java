package sa.datamine.invoice.controller;

import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AppUserService;
import sa.datamine.invoice.service.AuditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Login page. Accounts are created by an administrator in the Users screen, not here. */
@Controller
public class AuthController {

    @GetMapping("/login")
    public String login(@AuthenticationPrincipal CustomUserDetails principal) {
        return principal != null ? "redirect:/dashboard" : "auth/login";
    }
}
