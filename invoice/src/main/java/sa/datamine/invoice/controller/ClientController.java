package sa.datamine.invoice.controller;

import java.math.BigDecimal;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import sa.datamine.invoice.dto.ActiveFilterDto;
import sa.datamine.invoice.dto.ClientImportDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.FieldException;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.ClientBalanceService;
import sa.datamine.invoice.service.AuditSnapshot;
import sa.datamine.invoice.service.ClientImportService;
import sa.datamine.invoice.service.ClientService;

/** Client list, form, deletion and import. Every change is written to the audit log. */
@Controller
@RequestMapping("/clients")
@RequiredArgsConstructor
@Slf4j
public class ClientController {

    private final ClientService clientService;
    private final ClientImportService importService;
    private final AuditService auditService;
    private final ClientBalanceService balanceService;

    @GetMapping
    public String list(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String cid,
            @RequestParam(required = false) Integer countryId,
            @RequestParam(required = false) BigDecimal minNet,
            @RequestParam(required = false) BigDecimal maxNet,
            @RequestParam(defaultValue = "0") int page,
            Model model) {
        var result = clientService.findPage(name, cid, countryId, minNet, maxNet, page);
        var countries = clientService.getCountries();

        model.addAttribute("page", result);
        model.addAttribute("rows", result.getContent());
        // Net amount (debits = payments, minus credits = GP invoices) of each client of the page.
        model.addAttribute("netAmountByClient", balanceService.netByClient(result.getContent().stream()
                .flatMap(group -> group.getClients().stream()).map(Client::getIdClient).toList()));
        model.addAttribute("name", name);
        model.addAttribute("cid", cid);
        model.addAttribute("countryId", countryId);
        model.addAttribute("minNet", minNet);
        model.addAttribute("maxNet", maxNet);
        model.addAttribute("countries", countries);

        // Pager links keep every filter.
        String base = listUrl(name, cid, countryId, minNet, maxNet);
        model.addAttribute("pageBase", base + (base.contains("?") ? "&" : "?"));

        // One removable chip per active filter.
        List<ActiveFilterDto> activeFilters = new ArrayList<>();
        if (hasText(name)) {
            activeFilters.add(new ActiveFilterDto("Client: " + name.trim(), listUrl(null, cid, countryId, minNet, maxNet)));
        }
        if (hasText(cid)) {
            activeFilters.add(new ActiveFilterDto("CID: " + cid.trim(), listUrl(name, null, countryId, minNet, maxNet)));
        }
        countries.stream().filter(country -> country.getIdCountry().equals(countryId)).findFirst()
                .ifPresent(country -> activeFilters.add(
                        new ActiveFilterDto("Country: " + country.getName(), listUrl(name, cid, null, minNet, maxNet))));
        if (minNet != null) {
            activeFilters.add(new ActiveFilterDto("Net amount min: " + minNet.toPlainString(),
                    listUrl(name, cid, countryId, null, maxNet)));
        }
        if (maxNet != null) {
            activeFilters.add(new ActiveFilterDto("Net amount max: " + maxNet.toPlainString(),
                    listUrl(name, cid, countryId, minNet, null)));
        }
        model.addAttribute("activeFilters", activeFilters);
        return "client/list";
    }

    /** URL of the client list with the given filters (and no page number). */
    private String listUrl(String name, String cid, Integer countryId, BigDecimal minNet, BigDecimal maxNet) {
        return UriComponentsBuilder.fromPath("/clients")
                .queryParamIfPresent("name", Optional.ofNullable(name).filter(this::hasText).map(String::trim))
                .queryParamIfPresent("cid", Optional.ofNullable(cid).filter(this::hasText).map(String::trim))
                .queryParamIfPresent("countryId", Optional.ofNullable(countryId))
                .queryParamIfPresent("minNet", Optional.ofNullable(minNet).map(BigDecimal::toPlainString))
                .queryParamIfPresent("maxNet", Optional.ofNullable(maxNet).map(BigDecimal::toPlainString))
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

    /** Session keys of the file waiting between its preview and its import. */
    static final String IMPORT_FILE = "clientImportFile";
    static final String IMPORT_NAME = "clientImportName";

    /** Import page: choose the customer list. Opening it forgets a file previewed earlier. */
    @GetMapping("/import")
    public String importPage(HttpSession session) {
        session.removeAttribute(IMPORT_FILE);
        session.removeAttribute(IMPORT_NAME);
        return "client/import";
    }

    /** Reads the chosen file without saving and shows the rows it gives; the file waits in the session. */
    @PostMapping(value = "/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public String previewImport(@RequestParam("file") MultipartFile file, HttpSession session, Model model) {
        try {
            byte[] content = file.getBytes();
            model.addAttribute("preview", importService.preview(file.getOriginalFilename(), content));
            session.setAttribute(IMPORT_FILE, content);
            session.setAttribute(IMPORT_NAME, file.getOriginalFilename());
        } catch (IOException | RuntimeException exception) {
            session.removeAttribute(IMPORT_FILE);
            session.removeAttribute(IMPORT_NAME);
            Flash.error(model, importError(exception));
        }
        return "client/import";
    }

    /**
     * Creates and updates the clients of the chosen file, or of the previewed one when no file is chosen, writes the
     * audit log and says how many clients were created and updated.
     */
    @PostMapping("/import")
    public String importClients(@RequestParam(value = "file", required = false) MultipartFile file,
            HttpSession session, RedirectAttributes redirectAttributes) {
        boolean chosen = file != null && !file.isEmpty();
        String name = chosen ? file.getOriginalFilename() : (String) session.getAttribute(IMPORT_NAME);
        if (!chosen && name == null) {
            Flash.error(redirectAttributes,
                    "The import cannot start: no file is chosen. Choose the customer list (Excel) first.");
            return "redirect:/clients/import";
        }
        try {
            byte[] content = chosen ? file.getBytes() : (byte[]) session.getAttribute(IMPORT_FILE);
            ClientImportDto result = importService.importFile(name, content);
            session.removeAttribute(IMPORT_FILE);
            session.removeAttribute(IMPORT_NAME);
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("file", result.getFileName());
            summary.put("sheet", result.getSheetName());
            summary.put("rowsRead", result.getRowsRead());
            summary.put("created", result.getCreated());
            summary.put("updated", result.getUpdated());
            summary.put("ignored", result.getIgnored());
            summary.put("withoutCountry", result.getWithoutCountry());
            auditService.record("IMPORT", "Client", null, "Clients imported", null, summary, "SUCCESS", null);
            Flash.success(redirectAttributes, "Import done: " + count(result.getRowsRead(), "row") + " read, "
                    + count(result.getCreated(), "client") + " created, "
                    + count(result.getUpdated(), "client") + " updated, "
                    + count(result.getWithoutCountry(), "client") + " without country, "
                    + count(result.getIgnored(), "row") + " ignored.");
            return "redirect:/clients";
        } catch (IOException | RuntimeException exception) {
            if (!(exception instanceof BusinessException)) {
                // Not a problem of the file the user can fix: the real cause is kept in the server log.
                log.error("Client import of {} failed", name, exception);
            }
            auditService.record("IMPORT", "Client", null, "Client import failed", null,
                    Map.of("file", String.valueOf(name)), "FAILURE", Map.of("error", importError(exception)));
            Flash.error(redirectAttributes, importError(exception));
            return "redirect:/clients/import";
        }
    }

    private static String count(long number, String word) {
        return String.format(Locale.US, "%,d", number) + " " + word + (number == 1 ? "" : "s");
    }

    /**
     * The reason of a refused import, never a technical one: a message of the service, a refusal of the database
     * (nothing is saved), or a file that cannot be read.
     */
    private static String importError(Exception exception) {
        if (exception instanceof BusinessException) {
            return exception.getMessage();
        }
        if (exception instanceof DataIntegrityViolationException) {
            return "The clients cannot be imported: the database refused them, so nothing is saved."
                    + " Tell an administrator (the reason is in the server log).";
        }
        return "The file cannot be imported: it cannot be read. Check that it is a valid Excel file.";
    }
}
