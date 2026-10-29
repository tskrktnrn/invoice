package sa.datamine.invoice.controller;

import java.util.NoSuchElementException;
import java.util.Optional;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import sa.datamine.invoice.dto.UserFormDto;
import sa.datamine.invoice.exception.EmailAlreadyUsedException;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AppUserService;

/**
 * User management: list, register, edit (role, status, password) and delete. Administrators only.
 * The same rule is set twice on purpose: on the URL (SecurityConfig) and on the class (here).
 */
@Controller
@RequestMapping("/users")
@PreAuthorize("hasRole('ADMINISTRATOR')")
@RequiredArgsConstructor
public class UserController {

    private static final int PASSWORD_MIN = 8;
    /** 72 = limit of BCrypt (bytes). */
    private static final int PASSWORD_MAX = 72;

    private final AppUserService appUserService;

    @GetMapping
    public String list(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @AuthenticationPrincipal CustomUserDetails principal,
            Model model) {
        var result = appUserService.findPage(q, page);

        model.addAttribute("page", result);
        model.addAttribute("users", result.getContent());
        model.addAttribute("q", q);
        model.addAttribute("currentUserId", principal.getId());

        // Pager links keep the search text.
        String base = UriComponentsBuilder.fromPath("/users")
                .queryParamIfPresent("q", Optional.ofNullable(q).filter(text -> !text.isBlank()))
                .build().encode().toUriString();
        model.addAttribute("pageBase", base + (base.contains("?") ? "&" : "?"));
        return "user/list";
    }

    @GetMapping("/new")
    public String registerForm(@AuthenticationPrincipal CustomUserDetails principal, Model model) {
        UserFormDto form = new UserFormDto();
        form.setRoleId(appUserService.defaultRoleId());       // Member preselected
        form.setStatusId(appUserService.defaultStatusId());   // Active preselected
        return formView(form, principal, model, 0);
    }

    @GetMapping("/edit/{id}")
    public String editForm(@PathVariable Integer id,
                           @RequestParam(defaultValue = "0") int historyPage,
                           @AuthenticationPrincipal CustomUserDetails principal,
                           Model model,
                           RedirectAttributes redirectAttributes) {
        try {
            return formView(appUserService.findForm(id), principal, model, historyPage);
        } catch (NoSuchElementException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/users";
        }
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("userForm") UserFormDto form,
                       BindingResult result,
                       @AuthenticationPrincipal CustomUserDetails principal,
                       Model model,
                       RedirectAttributes redirectAttributes) {
        checkPassword(form, result);
        if (result.hasErrors()) {
            return formView(form, principal, model, 0);
        }
        try {
            appUserService.save(form, principal.getId());
        } catch (EmailAlreadyUsedException e) {
            result.rejectValue("email", "duplicate", e.getMessage());
            return formView(form, principal, model, 0);
        } catch (NoSuchElementException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/users";
        } catch (IllegalArgumentException e) {
            // "own role" and "unknown role" belong to the role field, the others to the status field.
            result.rejectValue(e.getMessage().contains("status") ? "statusId" : "roleId", "invalid", e.getMessage());
            return formView(form, principal, model, 0);
        }
        redirectAttributes.addFlashAttribute("success",
                "User " + form.getEmail().trim().toLowerCase() + (form.isCreation() ? " registered" : " updated"));
        return "redirect:/users";
    }

    /** POST (with the CSRF token), not GET: deleting a user is not a link that can be followed by accident. */
    @PostMapping("/delete/{id}")
    public String delete(@PathVariable Integer id,
                         @AuthenticationPrincipal CustomUserDetails principal,
                         RedirectAttributes redirectAttributes) {
        try {
            appUserService.delete(id, principal.getId());
            redirectAttributes.addFlashAttribute("success", "User deleted");
        } catch (NoSuchElementException | IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/users";
    }

    /** Password: required when registering, optional when editing (blank = keep the current one). */
    private void checkPassword(UserFormDto form, BindingResult result) {
        if (form.isCreation() && !form.hasPassword()) {
            result.rejectValue("password", "required", "Password is required");
        } else if (form.hasPassword()) {
            int length = form.getPassword().length();
            if (length < PASSWORD_MIN || length > PASSWORD_MAX) {
                result.rejectValue("password", "size", "Between " + PASSWORD_MIN + " and " + PASSWORD_MAX + " characters");
            } else if (!form.getPassword().equals(form.getConfirmPassword())) {
                result.rejectValue("confirmPassword", "mismatch", "Password mismatched");
            }
        }
    }

    /**
     * Every return to the form needs the roles and the statuses; editing your own account locks both selects.
     * An existing user also shows its history (5 per page).
     */
    private String formView(UserFormDto form, CustomUserDetails principal, Model model, int historyPage) {
        model.addAttribute("userForm", form);
        model.addAttribute("roles", appUserService.findRoles());
        model.addAttribute("statuses", appUserService.findStatuses());
        model.addAttribute("ownAccount", !form.isCreation() && form.getIdUser().equals(principal.getId()));
        if (!form.isCreation()) {
            var history = appUserService.findHistoryPage(form.getIdUser(), historyPage);
            model.addAttribute("history", history);
            model.addAttribute("historyBase", "/users/edit/" + form.getIdUser() + "?");
        }
        return "user/form";
    }
}
