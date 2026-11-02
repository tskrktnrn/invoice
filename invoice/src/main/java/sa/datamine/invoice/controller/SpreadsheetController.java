package sa.datamine.invoice.controller;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.ui.Model;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.ActiveFilterDto;
import sa.datamine.invoice.dto.SpreadsheetDetailsFormDto;
import sa.datamine.invoice.dto.SpreadsheetFormDto;
import sa.datamine.invoice.dto.SpreadsheetMatchingDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Country;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.entity.SpreadsheetStatus;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.ClientService;
import sa.datamine.invoice.service.CurrencyService;
import sa.datamine.invoice.service.SpreadsheetMatchingService;
import sa.datamine.invoice.service.SpreadsheetService;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.AuditSnapshot;

@Controller
@RequestMapping("/spreadsheets")
@RequiredArgsConstructor
public class SpreadsheetController {

    private final SpreadsheetService spreadsheetService;
    private final ClientService clientService;
    private final CurrencyService currencyService;
    private final SpreadsheetMatchingService matchingService;
    private final AuditService auditService;

    @GetMapping
        public String list(
                        @RequestParam(required = false) List<Integer> clientIds,
                        @RequestParam(required = false) List<Integer> countryIds,
                        @RequestParam(required = false) String statusCode,
                        @RequestParam(required = false) LocalDate dateFrom,
                        @RequestParam(required = false) LocalDate dateTo,
                        @RequestParam(defaultValue = "0") int page,
                        Model model) {

                Page<Spreadsheet> result = spreadsheetService.search(
                                clientIds, countryIds, statusCode,
                                dateFrom == null ? null : dateFrom.atStartOfDay(),
                                dateTo == null ? null : dateTo.plusDays(1).atStartOfDay(),
                                page);
                var spreadsheets = result.getContent();

        model.addAttribute("page", result);
        model.addAttribute(
                "spreadsheets",
                spreadsheets
        );
        model.addAttribute("latestHistoryBySpreadsheet",
                spreadsheetService.findLatestHistoryBySpreadsheet(spreadsheets));
        model.addAttribute("attachmentsBySpreadsheet",
                spreadsheetService.findAttachmentsBySpreadsheet(spreadsheets));
        var statuses = spreadsheetService.findStatuses();
        var clients = clientService.findAll();
        var countries = clientService.getCountries();

        model.addAttribute("statuses", statuses);
        model.addAttribute("clients", clients);
        model.addAttribute("countries", countries);
        model.addAttribute("selectedClientIds", clientIds == null ? List.of() : clientIds);
        model.addAttribute("selectedCountryIds", countryIds == null ? List.of() : countryIds);
        model.addAttribute("statusCode", statusCode);
        model.addAttribute("dateFrom", dateFrom);
        model.addAttribute("dateTo", dateTo);

        // Pager links keep the active filters: everything except the page number.
        String base = listUrl(clientIds, countryIds, statusCode, dateFrom, dateTo);
        model.addAttribute("pageBase", base + (base.contains("?") ? "&" : "?"));

        // One removable chip per active filter.
        List<ActiveFilterDto> activeFilters = new ArrayList<>();
        for (Client client : clients) {
            if (clientIds != null && clientIds.contains(client.getIdClient())) {
                List<Integer> rest = new ArrayList<>(clientIds);
                rest.remove(client.getIdClient());
                activeFilters.add(new ActiveFilterDto("Client: " + client.getName(),
                        listUrl(rest, countryIds, statusCode, dateFrom, dateTo)));
            }
        }
        for (Country country : countries) {
            if (countryIds != null && countryIds.contains(country.getIdCountry())) {
                List<Integer> rest = new ArrayList<>(countryIds);
                rest.remove(country.getIdCountry());
                activeFilters.add(new ActiveFilterDto("Country: " + country.getName(),
                        listUrl(clientIds, rest, statusCode, dateFrom, dateTo)));
            }
        }
        for (SpreadsheetStatus status : statuses) {
            if (status.getCode().equals(statusCode)) {
                activeFilters.add(new ActiveFilterDto("Status: " + status.getValue(),
                        listUrl(clientIds, countryIds, null, dateFrom, dateTo)));
            }
        }
        if (dateFrom != null) {
            activeFilters.add(new ActiveFilterDto("Date min: " + dateFrom,
                    listUrl(clientIds, countryIds, statusCode, null, dateTo)));
        }
        if (dateTo != null) {
            activeFilters.add(new ActiveFilterDto("Date max: " + dateTo,
                    listUrl(clientIds, countryIds, statusCode, dateFrom, null)));
        }
        model.addAttribute("activeFilters", activeFilters);

        return "spreadsheet/list";
    }

    /** URL of the spreadsheet list with the given filters (and no page number). */
    private String listUrl(List<Integer> clientIds, List<Integer> countryIds, String statusCode,
            LocalDate dateFrom, LocalDate dateTo) {
        UriComponentsBuilder uri = UriComponentsBuilder.fromPath("/spreadsheets");
        if (clientIds != null && !clientIds.isEmpty()) {
            uri.queryParam("clientIds", clientIds);
        }
        if (countryIds != null && !countryIds.isEmpty()) {
            uri.queryParam("countryIds", countryIds);
        }
        if (statusCode != null && !statusCode.isBlank()) {
            uri.queryParam("statusCode", statusCode);
        }
        if (dateFrom != null) {
            uri.queryParam("dateFrom", dateFrom);
        }
        if (dateTo != null) {
            uri.queryParam("dateTo", dateTo);
        }
        return uri.build().encode().toUriString();
    }

        @GetMapping("/attachments/{id}")
        public ResponseEntity<Resource> previewAttachment(@PathVariable Integer id) {
                var attachment = spreadsheetService.findAttachment(id);
                Path path = Paths.get(attachment.getPath()).toAbsolutePath().normalize();

                try {
                        Resource resource = new UrlResource(path.toUri());
                        if (!resource.exists() || !resource.isReadable()) {
                                return ResponseEntity.notFound().build();
                        }

                        String contentType = Files.probeContentType(path);
                        MediaType mediaType = contentType == null
                                        ? MediaType.APPLICATION_OCTET_STREAM
                                        : MediaType.parseMediaType(contentType);

                        return ResponseEntity.ok()
                                        .contentType(mediaType)
                                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                                        "inline; filename=\"" + attachment.getName() + "\"")
                                        .body(resource);
                } catch (Exception exception) {
                        return ResponseEntity.internalServerError().build();
                }
        }

    @GetMapping("/new")
    public String create(Model model) {

        SpreadsheetFormDto form = new SpreadsheetFormDto();
        form.setDateAdd(LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES));

        model.addAttribute(
                "spreadsheet",
                form
        );

        loadReferences(model);

        return "spreadsheet/form";
    }

    @GetMapping("/edit/{id}")
    public String edit(
            @PathVariable Integer id,
            Model model
    ) {

        model.addAttribute(
                "spreadsheet",
                toForm(spreadsheetService.findById(id))
        );

        loadReferences(model);

        return "spreadsheet/form";
    }

        @GetMapping("/view/{id}")
        public String view(
                        @PathVariable Integer id,
                        @RequestParam(defaultValue = "0") int gpPage,
                        @RequestParam(defaultValue = "0") int historyPage,
                        Model model) {
                Spreadsheet spreadsheet = spreadsheetService.findById(id);
                auditService.record("VIEW", "Spreadsheet", id, "Spreadsheet viewed",
                        null, null, "SUCCESS", java.util.Map.of("sensitive", true));
                SpreadsheetMatchingDto matching = matchingService.loadGroup(id);

                SpreadsheetDetailsFormDto detailsForm = new SpreadsheetDetailsFormDto();
                if (spreadsheet.getReceivedCurrency() != null) {
                        detailsForm.setCurrencyId(spreadsheet.getReceivedCurrency().getIdCurrency());
                }

                var gpLinks = matchingService.findLinksPage(matching, gpPage);
                var histories = matchingService.findHistoryPage(id, historyPage);

                model.addAttribute("spreadsheet", spreadsheet);
                model.addAttribute("matching", matching);
                model.addAttribute("gpLinks", gpLinks);
                model.addAttribute("histories", histories);
                // Each pager keeps the page of the other table.
                model.addAttribute("gpPageBase", "/spreadsheets/view/" + id + "?historyPage=" + histories.getNumber() + "&");
                model.addAttribute("historyPageBase", "/spreadsheets/view/" + id + "?gpPage=" + gpLinks.getNumber() + "&");
                model.addAttribute("attachments", spreadsheetService.findAttachments(id));
                model.addAttribute("currencies", currencyService.findAll());
                model.addAttribute("detailsForm", detailsForm);
                return "spreadsheet/view";
        }

    @PostMapping("/save")
    public String save(
            @ModelAttribute SpreadsheetFormDto spreadsheet,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {

        boolean creating = spreadsheet.getIdSpreadsheet() == null;
        Spreadsheet old = creating ? null : spreadsheetService.findById(spreadsheet.getIdSpreadsheet());
        Spreadsheet saved = spreadsheetService.save(spreadsheet, principal.getId());
        auditService.record(creating ? "CREATE" : "UPDATE", "Spreadsheet", saved.getIdSpreadsheet(),
                creating ? "Spreadsheet created" : "Spreadsheet updated",
                old == null ? null : AuditSnapshot.spreadsheet(old), AuditSnapshot.spreadsheet(saved), "SUCCESS", null);

        return "redirect:/spreadsheets";
    }

        private SpreadsheetFormDto toForm(sa.datamine.invoice.entity.Spreadsheet spreadsheet) {
                SpreadsheetFormDto form = new SpreadsheetFormDto();
                form.setIdSpreadsheet(spreadsheet.getIdSpreadsheet());
                form.setDateAdd(spreadsheet.getDateAdd());
                form.setClientId(spreadsheet.getClient().getIdClient());
                form.setDescription(spreadsheet.getDescription());
                form.setInvoiceId(spreadsheet.getInvoiceId());
                form.setInvoiceAmount(spreadsheet.getInvoiceAmount());
                form.setReceivedAmount(spreadsheet.getReceivedAmount());
                if (spreadsheet.getReceivedCurrency() != null) {
                        form.setReceivedCurrencyId(spreadsheet.getReceivedCurrency().getIdCurrency());
                }
                return form;
        }

    @GetMapping("/delete/{id}")
    public String delete(
            @PathVariable Integer id,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {

        Spreadsheet old = spreadsheetService.findById(id);
        spreadsheetService.delete(id, principal.getId());
        auditService.record("DELETE", "Spreadsheet", id, "Spreadsheet deleted",
                AuditSnapshot.spreadsheet(old), null, "SUCCESS", null);

        return "redirect:/spreadsheets";
    }

    private void loadReferences(Model model) {

        model.addAttribute(
                "clients",
                clientService.findAll()
        );

        model.addAttribute(
                "currencies",
                currencyService.findAll()
        );

        // Shown read-only: the invoice currency itself is set by SpreadsheetService.
        model.addAttribute(
                "invoiceCurrency",
                currencyService.findUsd()
        );
    }
}