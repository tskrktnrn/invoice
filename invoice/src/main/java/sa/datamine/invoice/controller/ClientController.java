package sa.datamine.invoice.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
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

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.ActiveFilterDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.FieldException;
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
            @RequestParam(required = false) String cid,
            @RequestParam(required = false) Integer countryId,
            @RequestParam(defaultValue = "0") int page,
            Model model) {
        var result = clientService.findPage(name, cid, countryId, page);
        var countries = clientService.getCountries();

        model.addAttribute("page", result);
        model.addAttribute("rows", result.getContent());
        model.addAttribute("name", name);
        model.addAttribute("cid", cid);
        model.addAttribute("countryId", countryId);
        model.addAttribute("countries", countries);

        // Pager links keep every filter.
        String base = listUrl(name, cid, countryId);
        model.addAttribute("pageBase", base + (base.contains("?") ? "&" : "?"));

        // One removable chip per active filter.
        List<ActiveFilterDto> activeFilters = new ArrayList<>();
        if (hasText(name)) {
            activeFilters.add(new ActiveFilterDto("Client: " + name.trim(), listUrl(null, cid, countryId)));
        }
        if (hasText(cid)) {
            activeFilters.add(new ActiveFilterDto("CID: " + cid.trim(), listUrl(name, null, countryId)));
        }
        countries.stream().filter(country -> country.getIdCountry().equals(countryId)).findFirst()
                .ifPresent(country -> activeFilters.add(
                        new ActiveFilterDto("Country: " + country.getName(), listUrl(name, cid, null))));
        model.addAttribute("activeFilters", activeFilters);
        return "client/list";
    }

    /** URL of the client list with the given filters (and no page number). */
    private String listUrl(String name, String cid, Integer countryId) {
        return UriComponentsBuilder.fromPath("/clients")
                .queryParamIfPresent("name", Optional.ofNullable(name).filter(this::hasText).map(String::trim))
                .queryParamIfPresent("cid", Optional.ofNullable(cid).filter(this::hasText).map(String::trim))
                .queryParamIfPresent("countryId", Optional.ofNullable(countryId))
                .build().encode().toUriString();
    }

    private boolean hasText(String text) {
        return text != null && !text.isBlank();
    }

    @GetMapping("/new")
    public String createForm(Model model) {
        model.addAttribute("client", new Client());
        return form(model);
    }

    @GetMapping("/edit/{id}")
    public String edit(@PathVariable Integer id, Model model) {
        model.addAttribute("client", clientService.findById(id));
        return form(model);
    }

    /** The client form (its client is in the model) with the countries to choose from and the clients linked with it. */
    private String form(Model model) {
        model.addAttribute("countries", clientService.getCountries());
        Client client = (Client) model.getAttribute("client");
        model.addAttribute("linkedClients", clientService.findLinkedWith(client.getIdClient()));
        return "client/form";
    }

    /** POST (with the CSRF token), not GET: deleting a client is not a link that can be followed by accident. */
    @PostMapping("/delete/{id}")
    public String delete(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        Map<String, Object> before = AuditSnapshot.client(clientService.findById(id));
        try {
            clientService.delete(id);
            auditService.record("DELETE", "Client", id, "Client deleted", before, null, "SUCCESS", null);
            Flash.success(redirectAttributes, "Client " + before.get("name") + " deleted.");
        } catch (DataIntegrityViolationException exception) {
            // Still used by payments: the foreign key refuses the deletion.
            auditService.record("DELETE", "Client", id, "Client deletion refused", null, null, "FAILURE",
                    Map.of("reason", "used by payments"));
            Flash.error(redirectAttributes, "Client " + before.get("name")
                    + " cannot be deleted: it is used by payments."
                    + " Delete these payments or give them another client first.");
        }
        return "redirect:/clients";
    }

    @PostMapping("/save")
    public String save(@ModelAttribute Client client, BindingResult result, Model model,
            RedirectAttributes redirectAttributes) {
        // Stored without surrounding spaces; an optional field left blank is stored as NULL, never as "".
        client.setName(client.getName() == null ? null : client.getName().trim());
        client.setCid(hasText(client.getCid()) ? client.getCid().trim() : null);
        client.setBillingAddress(hasText(client.getBillingAddress()) ? client.getBillingAddress().trim() : null);
        if (result.hasErrors()) {
            return form(model);
        }

        // The "before" values are read before the save: the save updates the loaded client in place.
        boolean creating = client.getIdClient() == null;
        Map<String, Object> before = creating ? null : AuditSnapshot.client(clientService.findById(client.getIdClient()));
        Client saved;
        try {
            saved = clientService.save(client);
        } catch (FieldException exception) {
            // CID already used: shown under its field.
            result.rejectValue(exception.getField(), "invalid", exception.getMessage());
            return form(model);
        } catch (BusinessException exception) {
            Flash.error(model, exception.getMessage());
            return form(model);
        }
        auditService.record(creating ? "CREATE" : "UPDATE", "Client", saved.getIdClient(),
                creating ? "Client created" : "Client updated",
                before, AuditSnapshot.client(saved), "SUCCESS", null);
        Flash.success(redirectAttributes, "Client " + saved.getName() + (creating ? " created." : " updated."));
        return "redirect:/clients";
    }
}
