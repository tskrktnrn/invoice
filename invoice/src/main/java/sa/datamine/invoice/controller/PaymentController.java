package sa.datamine.invoice.controller;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.apache.poi.openxml4j.exceptions.InvalidFormatException;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.ActiveFilterDto;
import sa.datamine.invoice.dto.PaymentDetailsFormDto;
import sa.datamine.invoice.dto.PaymentFormDto;
import sa.datamine.invoice.dto.PaymentMatchingDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Country;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentStatus;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.AuditSnapshot;
import sa.datamine.invoice.service.ClientService;
import sa.datamine.invoice.service.CurrencyService;
import sa.datamine.invoice.service.PaymentMatchingService;
import sa.datamine.invoice.service.PaymentService;
import sa.datamine.invoice.service.PaymentCsvImportService;

/** Payment list (with filters), form, view page, attachments and deletion. Every change is written to the audit log. */
@Controller
@RequestMapping("/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final ClientService clientService;
    private final CurrencyService currencyService;
    private final PaymentMatchingService matchingService;
    private final AuditService auditService;
    private final PaymentCsvImportService csvImportService;

    @GetMapping
    public String list(
            @RequestParam(required = false) List<Integer> clientIds,
            @RequestParam(required = false) List<Integer> countryIds,
            @RequestParam(required = false) String statusCode,
            @RequestParam(required = false) LocalDate dateFrom,
            @RequestParam(required = false) LocalDate dateTo,
            @RequestParam(defaultValue = "0") int page,
            Model model) {

        Page<Payment> result = paymentService.search(
                clientIds, countryIds, statusCode,
                dateFrom == null ? null : dateFrom.atStartOfDay(),
                dateTo == null ? null : dateTo.plusDays(1).atStartOfDay(),
                page);
        var payments = result.getContent();

        model.addAttribute("page", result);
        model.addAttribute("payments", payments);
        model.addAttribute("latestHistoryByPayment",
                paymentService.findLatestHistoryByPayment(payments));
        model.addAttribute("attachmentsByPayment",
                paymentService.findAttachmentsByPayment(payments));
        var statuses = paymentService.findStatuses();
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
                activeFilters.add(new ActiveFilterDto("Client: " + (client.getAccountNumber() == null
                        ? client.getName() : client.getAccountNumber() + " - " + client.getName()),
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
        for (PaymentStatus status : statuses) {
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

        return "payment/list";
    }

    /** URL of the payment list with the given filters (and no page number). */
    private String listUrl(List<Integer> clientIds, List<Integer> countryIds, String statusCode,
            LocalDate dateFrom, LocalDate dateTo) {
        UriComponentsBuilder uri = UriComponentsBuilder.fromPath("/payments");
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
        var attachment = paymentService.findAttachment(id);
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
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + attachment.getName() + "\"")
                    .body(resource);
        } catch (IOException exception) {
            return ResponseEntity.internalServerError().build();
        }
    }

    @GetMapping("/new")
    public String create(Model model) {
        PaymentFormDto form = new PaymentFormDto();
        form.setDateAdd(LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES));
        model.addAttribute("payment", form);
        loadReferences(model);
        return "payment/form";
    }

    @GetMapping("/edit/{id}")
    public String edit(@PathVariable Integer id, Model model) {
        model.addAttribute("payment", toForm(paymentService.findById(id)));
        loadReferences(model);
        return "payment/form";
    }

    @GetMapping("/view/{id}")
    public String view(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "0") int gpPage,
            @RequestParam(defaultValue = "0") int historyPage,
            Model model) {
        Payment payment = paymentService.findById(id);
        auditService.record("VIEW", "Payment", id, "Payment viewed",
                null, null, "SUCCESS", Map.of("sensitive", true));
        PaymentMatchingDto matching = matchingService.loadGroup(id);

        PaymentDetailsFormDto detailsForm = new PaymentDetailsFormDto();
        if (payment.getReceivedCurrency() != null) {
            detailsForm.setCurrencyId(payment.getReceivedCurrency().getIdCurrency());
        }

        var gpLinks = matchingService.findLinksPage(matching, gpPage);
        var histories = matchingService.findHistoryPage(id, historyPage);

        model.addAttribute("payment", payment);
        model.addAttribute("matching", matching);
        model.addAttribute("gpLinks", gpLinks);
        model.addAttribute("histories", histories);
        // Each pager keeps the page of the other table.
        model.addAttribute("gpPageBase", "/payments/view/" + id + "?historyPage=" + histories.getNumber() + "&");
        model.addAttribute("historyPageBase", "/payments/view/" + id + "?gpPage=" + gpLinks.getNumber() + "&");
        model.addAttribute("attachments", paymentService.findAttachments(id));
        model.addAttribute("currencies", currencyService.findAll());
        model.addAttribute("detailsForm", detailsForm);
        return "payment/view";
    }

    @PostMapping("/save")
    public String save(
            @ModelAttribute PaymentFormDto payment,
            @AuthenticationPrincipal CustomUserDetails principal,
            Model model) {
        // The "before" values are read before the save: the save updates the loaded payment in place.
        boolean creating = payment.getIdPayment() == null;
        try {
            Map<String, Object> before = creating ? null
                    : AuditSnapshot.payment(paymentService.findById(payment.getIdPayment()));
            Payment saved = paymentService.save(payment, principal.getId());
            auditService.record(creating ? "CREATE" : "UPDATE", "Payment", saved.getIdPayment(),
                    creating ? "Payment created" : "Payment updated",
                    before, AuditSnapshot.payment(saved), "SUCCESS", null);
            return "redirect:/payments";
        } catch (IllegalArgumentException exception) {
            // Back to the form with what was typed (the attachment is chosen again) and the reason.
            model.addAttribute("payment", payment);
            model.addAttribute("error", exception.getMessage());
            loadReferences(model);
            return "payment/form";
        }
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public String importCsv(@RequestParam("file") MultipartFile file) throws IOException {
        csvImportService.loadCsv(file);
        return "redirect:/payments";
    }

    @PostMapping(value = "/import-excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        public String importExcel(@RequestParam("file") MultipartFile file)
            throws IOException, InvalidFormatException {
        csvImportService.loadExcel(file);
        return "redirect:/payments";
    }

    /** POST (with the CSRF token), not GET: deleting a payment is not a link that can be followed by accident. */
    @PostMapping("/delete/{id}")
    public String delete(
            @PathVariable Integer id,
            @AuthenticationPrincipal CustomUserDetails principal) {
        Map<String, Object> before = AuditSnapshot.payment(paymentService.findById(id));
        paymentService.delete(id, principal.getId());
        auditService.record("DELETE", "Payment", id, "Payment deleted", before, null, "SUCCESS", null);
        return "redirect:/payments";
    }

    private PaymentFormDto toForm(Payment payment) {
        PaymentFormDto form = new PaymentFormDto();
        form.setIdPayment(payment.getIdPayment());
        form.setDateAdd(payment.getDateAdd());
        if (payment.getClient() != null) {
            form.setClientId(payment.getClient().getIdClient());
        }
        form.setDescription(payment.getDescription());
        form.setInvoiceId(payment.getInvoiceId());
        form.setInvoiceAmount(payment.getInvoiceAmount());
        form.setReceivedAmount(payment.getReceivedAmount());
        if (payment.getReceivedCurrency() != null) {
            form.setReceivedCurrencyId(payment.getReceivedCurrency().getIdCurrency());
        }
        return form;
    }

    private void loadReferences(Model model) {
        model.addAttribute("clients", clientService.findAll());
        // Received currency: the currencies of the two banks only (USD, ZAR).
        model.addAttribute("currencies", currencyService.findReceivedCurrencies());
        // Shown read-only: the invoice currency itself is set by PaymentService.
        model.addAttribute("invoiceCurrency", currencyService.findUsd());
    }
}
