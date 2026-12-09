package sa.datamine.invoice.controller;

import java.util.ArrayList;
import java.util.List;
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
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.FieldException;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AppUserService;

/**
 * User management: list, edit the status, switch the status from the list. Administrators only. Accounts are created
 * and their roles given by Microsoft Entra ID (AppUserService.signIn), not here.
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

    @GetMapping("/edit/{id}")
    public String editForm(@PathVariable Integer id,
                           @RequestParam(defaultValue = "0") int historyPage,
                           @AuthenticationPrincipal CustomUserDetails principal,
                           Model model) {
        return formView(appUserService.findForm(id), principal, model, historyPage);
    }

    @PostMapping("/save")
    public String save(@Valid @ModelAttribute("userForm") UserFormDto form,
                       BindingResult result,
                       @AuthenticationPrincipal CustomUserDetails principal,
                       Model model,
                       RedirectAttributes redirectAttributes) {
        if (result.hasErrors()) {
            return formView(form, principal, model, 0);
        }
        AppUser user;
        try {
            user = appUserService.updateStatus(form, principal.getId());
        } catch (FieldException exception) {
            // Own status, status not found: shown under the field.
            result.rejectValue(exception.getField(), "invalid", exception.getMessage());
            return formView(form, principal, model, 0);
        }
        Flash.success(redirectAttributes, "User " + user.getName() + " updated.");
        return "redirect:/users";
    }

    /** List button: an active user becomes inactive and the other way round (written to the history). */
    @PostMapping("/switch-status/{id}")
    public String switchStatus(@PathVariable Integer id,
                               @AuthenticationPrincipal CustomUserDetails principal,
                               RedirectAttributes redirectAttributes) {
        try {
            AppUser user = appUserService.switchStatus(id, principal.getId());
            Flash.success(redirectAttributes,
                    "User " + user.getName() + " is now " + user.getUserStatus().getValue().toLowerCase() + ".");
        } catch (BusinessException exception) {
            Flash.error(redirectAttributes, exception.getMessage());
        }
        return "redirect:/users";
    }

    /**
     * Every return to the form needs the user (name, email and role, read-only) and the statuses; editing your own
     * account locks the status. The history of the user is shown below (5 per page).
     */
    private String formView(UserFormDto form, CustomUserDetails principal, Model model, int historyPage) {
        model.addAttribute("userForm", form);
        model.addAttribute("user", appUserService.findUser(form.getIdUser()));
        model.addAttribute("statuses", appUserService.findStatuses());
        model.addAttribute("ownAccount", form.getIdUser().equals(principal.getId()));
        model.addAttribute("history", appUserService.findHistoryPage(form.getIdUser(), historyPage));
        model.addAttribute("historyBase", "/users/edit/" + form.getIdUser() + "?");
        return "user/form";
    }
}
