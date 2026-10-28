package sa.datamine.invoice.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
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
import sa.datamine.invoice.dto.SpreadsheetDetailsFormDto;
import sa.datamine.invoice.dto.SpreadsheetFormDto;
import sa.datamine.invoice.dto.SpreadsheetLinkFormDto;
import sa.datamine.invoice.dto.SpreadsheetMatchingDto;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.ClientService;
import sa.datamine.invoice.service.CurrencyService;
import sa.datamine.invoice.service.SpreadsheetDetailsService;
import sa.datamine.invoice.service.SpreadsheetMatchingService;
import sa.datamine.invoice.service.SpreadsheetService;

@Controller
@RequestMapping("/spreadsheets")
@RequiredArgsConstructor
public class SpreadsheetController {

    private final SpreadsheetService spreadsheetService;
    private final ClientService clientService;
    private final CurrencyService currencyService;
    private final SpreadsheetMatchingService matchingService;
    private final SpreadsheetDetailsService detailsService;

    @GetMapping
        public String list(
                        @RequestParam(required = false) List<Integer> clientIds,
                        @RequestParam(required = false) List<Integer> countryIds,
                        @RequestParam(required = false) String statusCode,
                        @RequestParam(required = false) BigDecimal minAmount,
                        @RequestParam(required = false) BigDecimal maxAmount,
                        @RequestParam(required = false) LocalDate dateFrom,
                        @RequestParam(required = false) LocalDate dateTo,
                        @RequestParam(defaultValue = "0") int page,
                        Model model) {

                Page<Spreadsheet> result = spreadsheetService.search(
                                clientIds, countryIds, statusCode, minAmount, maxAmount,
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
        model.addAttribute("statuses", spreadsheetService.findStatuses());
        model.addAttribute("clients", clientService.findAll());
        model.addAttribute("countries", clientService.getCountries());
        model.addAttribute("selectedClientIds", clientIds == null ? List.of() : clientIds);
        model.addAttribute("selectedCountryIds", countryIds == null ? List.of() : countryIds);
        model.addAttribute("statusCode", statusCode);
        model.addAttribute("minAmount", minAmount);
        model.addAttribute("maxAmount", maxAmount);
        model.addAttribute("dateFrom", dateFrom);
        model.addAttribute("dateTo", dateTo);

        // Pager links keep the active filters: everything except the page number.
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
        if (minAmount != null) {
            uri.queryParam("minAmount", minAmount.toPlainString());
        }
        if (maxAmount != null) {
            uri.queryParam("maxAmount", maxAmount.toPlainString());
        }
        if (dateFrom != null) {
            uri.queryParam("dateFrom", dateFrom);
        }
        if (dateTo != null) {
            uri.queryParam("dateTo", dateTo);
        }
        String base = uri.build().encode().toUriString();
        model.addAttribute("pageBase", base + (base.contains("?") ? "&" : "?"));

        return "spreadsheet/list";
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
                model.addAttribute("linkCandidates", detailsService.findLinkCandidates(spreadsheet, matching));
                model.addAttribute("currencies", currencyService.findAll());
                model.addAttribute("detailsForm", detailsForm);
                model.addAttribute("linkForm", new SpreadsheetLinkFormDto());
                return "spreadsheet/view";
        }

    @PostMapping("/save")
    public String save(
            @ModelAttribute SpreadsheetFormDto spreadsheet,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {

        spreadsheetService.save(spreadsheet, principal.getId());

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

        spreadsheetService.delete(id, principal.getId());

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