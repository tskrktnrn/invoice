package sa.datamine.invoice.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import sa.datamine.invoice.security.CustomUserDetails;

/**
 * Login page: the "Log in with Microsoft" button and the messages of a refused or ended session. Microsoft Entra ID
 * checks the person (password, MFA); accounts and roles come from Entra ID (EntraUserService), not from here.
 */
@Controller
public class AuthController {

    @GetMapping("/login")
    public String login(@AuthenticationPrincipal CustomUserDetails principal) {
        return principal != null ? "redirect:/dashboard" : "auth/login";
    }
}
