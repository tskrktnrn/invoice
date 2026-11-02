package sa.datamine.invoice.controller;

import sa.datamine.invoice.dto.RegisterRequestDto;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.exception.EmailAlreadyUsedException;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AppUserService;
import sa.datamine.invoice.service.AuditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequiredArgsConstructor
public class AuthController {

    private final AppUserService appUserService;
    private final AuditService auditService;

    @GetMapping("/login") 
    public String login(@AuthenticationPrincipal CustomUserDetails principal) {
        return principal != null ? "redirect:/dashboard" : "auth/login";
    }

    @GetMapping("register")
    public String registerForm(@AuthenticationPrincipal CustomUserDetails principal, Model model) {
        if(principal != null) {
            return "redirect:/dashboard";
        }
        model.addAttribute("registerRequest", new RegisterRequestDto());
        return "auth/register";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("registerRequest") RegisterRequestDto request, BindingResult result, RedirectAttributes redirectAttributes) {
        if(!request.isPasswordConfirmed()) {
            result.rejectValue("confirmPassword", "mismatch", "Password mismatched");
        }
        if(result.hasErrors()) {
            return "auth/register";
        }
        try {
            appUserService.register(request);
            auditService.record("CREATE", "AppUser", null, "User registered",
                    null, java.util.Map.of("email", request.getEmail().trim().toLowerCase(), "name", request.getName()),
                    "SUCCESS", null);
        } catch (EmailAlreadyUsedException e) {
            result.rejectValue("email", "duplicate", e.getMessage());
            return "auth/register";
        }
        redirectAttributes.addFlashAttribute("registered", true);
        return "redirect:/login";
    }
}
