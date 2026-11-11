package sa.datamine.invoice.controller;

import java.util.ArrayList;
import java.util.List;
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

import sa.datamine.invoice.dto.ActiveFilterDto;
import sa.datamine.invoice.dto.UserFormDto;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.exception.EmailAlreadyUsedException;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AppUserService;

/**
 * User management: list, register, edit (role, status), switch the status from the list. Administrators only.
 * No deletion: an account is retired by setting its status to inactive.
 * The same rule is set twice on purpose: on the URL (SecurityConfig) and on the class (here).
 */
@Controller
@RequestMapping("/users")
@PreAuthorize("hasRole('ADMINISTRATOR')")
@RequiredArgsConstructor
public class UserController {

    private final AppUserService appUserService;

    @GetMapping
    public String list(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) Integer statusId,
            @RequestParam(defaultValue = "0") int page,
            @AuthenticationPrincipal CustomUserDetails principal,
            Model model) {
        var result = appUserService.findPage(name, email, statusId, page);
        var statuses = appUserService.findStatuses();

        model.addAttribute("page", result);
        model.addAttribute("users", result.getContent());
        model.addAttribute("name", name);
        model.addAttribute("email", email);
        model.addAttribute("statusId", statusId);
        model.addAttribute("statuses", statuses);
        model.addAttribute("currentUserId", principal.getId());

        // Pager links keep every filter.
        String base = listUrl(name, email, statusId);
        model.addAttribute("pageBase", base + (base.contains("?") ? "&" : "?"));

        // One removable chip per active filter.
        List<ActiveFilterDto> activeFilters = new ArrayList<>();
        if (hasText(name)) {
            activeFilters.add(new ActiveFilterDto("Name: " + name.trim(), listUrl(null, email, statusId)));
        }
        if (hasText(email)) {
            activeFilters.add(new ActiveFilterDto("Email: " + email.trim(), listUrl(name, null, statusId)));
        }
        statuses.stream().filter(status -> status.getIdUserStatus().equals(statusId)).findFirst()
                .ifPresent(status -> activeFilters.add(
                        new ActiveFilterDto("Status: " + status.getValue(), listUrl(name, email, null))));
        model.addAttribute("activeFilters", activeFilters);
        return "user/list";
    }

    /** URL of the user list with the given filters (and no page number). */
    private String listUrl(String name, String email, Integer statusId) {
        return UriComponentsBuilder.fromPath("/users")
                .queryParamIfPresent("name", Optional.ofNullable(name).filter(this::hasText).map(String::trim))
                .queryParamIfPresent("email", Optional.ofNullable(email).filter(this::hasText).map(String::trim))
                .queryParamIfPresent("statusId", Optional.ofNullable(statusId))
                .build().encode().toUriString();
    }

    private boolean hasText(String text) {
        return text != null && !text.isBlank();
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
                "User " + (form.isCreation() ? "created" : "updated"));
        return "redirect:/users";
    }

    /** Password: chosen at registration only (an existing user changes their own with "Change my password"). */
    private void checkPassword(UserFormDto form, BindingResult result) {
        if (form.isCreation()) {
            try {
                AppUserService.checkNewPassword(form.getPassword(), form.getConfirmPassword());
            } catch (IllegalArgumentException exception) {
                result.rejectValue("password", "invalid", exception.getMessage());
            }
        }
    }

    /** List button: an active user becomes inactive and the other way round (written to the history). */
    @PostMapping("/switch-status/{id}")
    public String switchStatus(@PathVariable Integer id,
                               @AuthenticationPrincipal CustomUserDetails principal,
                               RedirectAttributes redirectAttributes) {
        try {
            AppUser user = appUserService.switchStatus(id, principal.getId());
            redirectAttributes.addFlashAttribute("success",
                    "User " + user.getName() + " is now " + user.getUserStatus().getValue().toLowerCase());
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("error", exception.getMessage());
        }
        return "redirect:/users";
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
