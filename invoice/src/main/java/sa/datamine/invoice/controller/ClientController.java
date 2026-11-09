package sa.datamine.invoice.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.ActiveFilterDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.AuditSnapshot;
import sa.datamine.invoice.service.ClientService;

/** Client list, form and deletion. Every change is written to the audit log. */
@Controller
@RequestMapping("/clients")
@RequiredArgsConstructor
public class ClientController {

    private final ClientService clientService;
    private final AuditService auditService;

    @GetMapping
    public String list(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String account,
            @RequestParam(defaultValue = "0") int page,
            Model model) {
        var result = clientService.findPage(name, account, page);

        model.addAttribute("page", result);
        model.addAttribute("clients", result.getContent());
        model.addAttribute("name", name);
        model.addAttribute("account", account);

        // Pager links keep both search texts.
        String base = listUrl(name, account);
        model.addAttribute("pageBase", base + (base.contains("?") ? "&" : "?"));

        // One removable chip per active filter.
        List<ActiveFilterDto> activeFilters = new ArrayList<>();
        if (hasText(name)) {
            activeFilters.add(new ActiveFilterDto("Name: " + name.trim(), listUrl(null, account)));
        }
        if (hasText(account)) {
            activeFilters.add(new ActiveFilterDto("Account number: " + account.trim(), listUrl(name, null)));
        }
        model.addAttribute("activeFilters", activeFilters);
        return "client/list";
    }

    /** URL of the client list with the given search texts (and no page number). */
    private String listUrl(String name, String account) {
        return UriComponentsBuilder.fromPath("/clients")
                .queryParamIfPresent("name", Optional.ofNullable(name).filter(this::hasText).map(String::trim))
                .queryParamIfPresent("account", Optional.ofNullable(account).filter(this::hasText).map(String::trim))
                .build().encode().toUriString();
    }

    private boolean hasText(String text) {
        return text != null && !text.isBlank();
    }

    @GetMapping("/new")
    public String createForm(Model model) {
        model.addAttribute("client", new Client());
        model.addAttribute("countries", clientService.getCountries());
        return "client/form";
    }

    @GetMapping("/edit/{id}")
    public String edit(@PathVariable Integer id, Model model) {
        model.addAttribute("client", clientService.findById(id));
        model.addAttribute("countries", clientService.getCountries());
        return "client/form";
    }

    /** POST (with the CSRF token), not GET: deleting a client is not a link that can be followed by accident. */
    @PostMapping("/delete/{id}")
    public String delete(@PathVariable Integer id) {
        Map<String, Object> before = AuditSnapshot.client(clientService.findById(id));
        clientService.delete(id);
        auditService.record("DELETE", "Client", id, "Client deleted", before, null, "SUCCESS", null);
        return "redirect:/clients";
    }

    @PostMapping("/save")
    public String save(@ModelAttribute Client client, BindingResult result, Model model) {
        // The account number is required (NOT NULL in the database) and stored without surrounding spaces.
        if (!hasText(client.getAccountNumber())) {
            result.rejectValue("accountNumber", "required", "Account number is required");
        } else {
            client.setAccountNumber(client.getAccountNumber().trim());
        }
        if (result.hasErrors()) {
            model.addAttribute("countries", clientService.getCountries());
            return "client/form";
        }

        // The "before" values are read before the save: the save updates the loaded client in place.
        boolean creating = client.getIdClient() == null;
        Map<String, Object> before = creating ? null : AuditSnapshot.client(clientService.findById(client.getIdClient()));
        Client saved = clientService.save(client);
        auditService.record(creating ? "CREATE" : "UPDATE", "Client", saved.getIdClient(),
                creating ? "Client created" : "Client updated",
                before, AuditSnapshot.client(saved), "SUCCESS", null);
        return "redirect:/clients";
    }
}
