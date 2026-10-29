package sa.datamine.invoice.controller;

import sa.datamine.invoice.dto.RegisterRequestDto;
import sa.datamine.invoice.exception.EmailAlreadyUsedException;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AppUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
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

    @GetMapping("/login") 
    public String login(@AuthenticationPrincipal CustomUserDetails principal) {
        return principal != null ? "redirect:/dashboard" : "auth/login";
    }

    private String registerView(Model model) {
        model.addAttribute("roles", appUserService.findRoles());
        return "auth/register";
    }

    @GetMapping("/register")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    public String registerForm(Model model) {
        RegisterRequestDto form = new RegisterRequestDto();
        form.setRoleId(appUserService.defaultRoleId());
        model.addAttribute("registerRequest", form);
        return registerView(model);
    }

    @PostMapping("/register")
    @PreAuthorize("hasRole('ADMINISTRATOR')")
    public String register(@Valid @ModelAttribute("registerRequest") RegisterRequestDto request, BindingResult result, RedirectAttributes redirectAttributes, Model model) {
        if(!request.isPasswordConfirmed()) {
            result.rejectValue("confirmPassword", "mismatch", "Password mismatched");
        }
        if(result.hasErrors()) {
            return registerView(model);
        }
        try {
            appUserService.register(request);
        } catch (EmailAlreadyUsedException e) {
            result.rejectValue("email", "duplicate", e.getMessage());
            return registerView(model);
        } catch (IllegalArgumentException e) {
            result.rejectValue("roleID", "invalid", e.getMessage());
            return registerView(model);
        }
        redirectAttributes.addFlashAttribute("success", "Account created for " + request.getEmail().trim());
        return "redirect:/register";
    }
}
