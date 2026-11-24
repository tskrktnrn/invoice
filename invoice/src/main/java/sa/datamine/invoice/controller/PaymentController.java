package sa.datamine.invoice.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.data.domain.Page;
import org.springframework.http.ContentDisposition;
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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.ActiveFilterDto;
import sa.datamine.invoice.dto.PaymentDetailsFormDto;
import sa.datamine.invoice.dto.PaymentFormDto;
import sa.datamine.invoice.dto.PaymentGroupDto;
import sa.datamine.invoice.dto.PaymentImportDto;
import sa.datamine.invoice.dto.PaymentMatchingDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Country;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentStatus;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.service.AttachmentType;
import sa.datamine.invoice.service.AuditSnapshot;
import sa.datamine.invoice.service.ClientService;
import sa.datamine.invoice.service.CurrencyService;
import sa.datamine.invoice.service.GpInvoiceService;
import sa.datamine.invoice.service.PaymentCsvImportService;
import sa.datamine.invoice.service.PaymentMatchingService;
import sa.datamine.invoice.service.PaymentService;

/** Payment list (with filters), form, view page, attachments and deletion. Every change is written to the audit log. */
@Controller
@RequestMapping("/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final ClientService clientService;
    private final CurrencyService currencyService;
    private final GpInvoiceService gpInvoiceService;
    private final PaymentMatchingService matchingService;
    private final AuditService auditService;
    private final PaymentCsvImportService csvImportService;

    @GetMapping
    public String list(
            @RequestParam(required = false) List<Integer> clientIds,
            @RequestParam(required = false) List<Integer> countryIds,
            @RequestParam(required = false) Integer currencyId,
            @RequestParam(required = false) String statusCode,
            @RequestParam(defaultValue = "false") boolean withoutClient,
            @RequestParam(defaultValue = "false") boolean withoutInvoice,
            @RequestParam(defaultValue = "false") boolean linked,
            @RequestParam(required = false) LocalDate dateFrom,
            @RequestParam(required = false) LocalDate dateTo,
            @RequestParam(defaultValue = "0") int page,
            Model model) {

        Page<PaymentGroupDto> result = paymentService.search(
                clientIds, countryIds, currencyId, statusCode, withoutClient, withoutInvoice, linked,
                dateFrom == null ? null : dateFrom.atStartOfDay(),
                dateTo == null ? null : dateTo.plusDays(1).atStartOfDay(),
                page);
        // Every payment of the page, the payments of the linked groups included.
        List<Payment> payments = result.getContent().stream().flatMap(row -> row.getPayments().stream()).toList();

        model.addAttribute("page", result);
        model.addAttribute("rows", result.getContent());
        model.addAttribute("latestHistoryByPayment",
                paymentService.findLatestHistoryByPayment(payments));
        model.addAttribute("attachmentsByPayment",
                paymentService.findAttachmentsByPayment(payments));
        var statuses = paymentService.findStatuses();
        var clients = clientService.findAll();
        var countries = clientService.getCountries();
        var currencies = currencyService.findReceivedCurrencies();

        model.addAttribute("statuses", statuses);
        model.addAttribute("clients", clients);
        model.addAttribute("countries", countries);
        model.addAttribute("currencies", currencies);
        model.addAttribute("currencyId", currencyId);
        model.addAttribute("selectedClientIds", clientIds == null ? List.of() : clientIds);
        model.addAttribute("selectedCountryIds", countryIds == null ? List.of() : countryIds);
        model.addAttribute("statusCode", statusCode);
        model.addAttribute("withoutClient", withoutClient);
        model.addAttribute("withoutInvoice", withoutInvoice);
        model.addAttribute("linked", linked);
        model.addAttribute("dateFrom", dateFrom);
        model.addAttribute("dateTo", dateTo);

        // Pager links keep the active filters: everything except the page number.
        String base = listUrl(clientIds, countryIds, currencyId, statusCode,
                withoutClient, withoutInvoice, linked, dateFrom, dateTo);
        model.addAttribute("pageBase", base + (base.contains("?") ? "&" : "?"));

        // One removable chip per active filter.
        List<ActiveFilterDto> activeFilters = new ArrayList<>();
        for (Client client : clients) {
            if (clientIds != null && clientIds.contains(client.getIdClient())) {
                List<Integer> rest = new ArrayList<>(clientIds);
                rest.remove(client.getIdClient());
                activeFilters.add(new ActiveFilterDto("Client: " + (client.getCid() == null
                        ? client.getName() : client.getName() + " - " + client.getCid()),
                        listUrl(rest, countryIds, currencyId, statusCode,
                                withoutClient, withoutInvoice, linked, dateFrom, dateTo)));
            }
        }
        for (Country country : countries) {
            if (countryIds != null && countryIds.contains(country.getIdCountry())) {
                List<Integer> rest = new ArrayList<>(countryIds);
                rest.remove(country.getIdCountry());
                activeFilters.add(new ActiveFilterDto("Country: " + country.getName(),
                        listUrl(clientIds, rest, currencyId, statusCode,
                                withoutClient, withoutInvoice, linked, dateFrom, dateTo)));
            }
        }
        for (Currency currency : currencies) {
            if (currency.getIdCurrency().equals(currencyId)) {
                activeFilters.add(new ActiveFilterDto("Currency received: " + currency.getCode(),
                        listUrl(clientIds, countryIds, null, statusCode,
                                withoutClient, withoutInvoice, linked, dateFrom, dateTo)));
            }
        }
        for (PaymentStatus status : statuses) {
            if (status.getCode().equals(statusCode)) {
                activeFilters.add(new ActiveFilterDto("Status: " + status.getValue(),
                        listUrl(clientIds, countryIds, currencyId, null,
                                withoutClient, withoutInvoice, linked, dateFrom, dateTo)));
            }
        }
        if (withoutClient) {
            activeFilters.add(new ActiveFilterDto("Without client",
                    listUrl(clientIds, countryIds, currencyId, statusCode,
                            false, withoutInvoice, linked, dateFrom, dateTo)));
        }
        if (withoutInvoice) {
            activeFilters.add(new ActiveFilterDto("Without invoice amount",
                    listUrl(clientIds, countryIds, currencyId, statusCode,
                            withoutClient, false, linked, dateFrom, dateTo)));
        }
        if (linked) {
            activeFilters.add(new ActiveFilterDto("Linked payments",
                    listUrl(clientIds, countryIds, currencyId, statusCode,
                            withoutClient, withoutInvoice, false, dateFrom, dateTo)));
        }
        if (dateFrom != null) {
            activeFilters.add(new ActiveFilterDto("Payment date from: " + dateFrom,
                    listUrl(clientIds, countryIds, currencyId, statusCode,
                            withoutClient, withoutInvoice, linked, null, dateTo)));
        }
        if (dateTo != null) {
            activeFilters.add(new ActiveFilterDto("Payment date to: " + dateTo,
                    listUrl(clientIds, countryIds, currencyId, statusCode,
                            withoutClient, withoutInvoice, linked, dateFrom, null)));
        }
        model.addAttribute("activeFilters", activeFilters);

        return "payment/list";
    }

    /** URL of the payment list with the given filters (and no page number). */
    private String listUrl(List<Integer> clientIds, List<Integer> countryIds, Integer currencyId, String statusCode,
            boolean withoutClient, boolean withoutInvoice, boolean linked, LocalDate dateFrom,
            LocalDate dateTo) {
        UriComponentsBuilder uri = UriComponentsBuilder.fromPath("/payments");
        if (clientIds != null && !clientIds.isEmpty()) {
            uri.queryParam("clientIds", clientIds);
        }
        if (countryIds != null && !countryIds.isEmpty()) {
            uri.queryParam("countryIds", countryIds);
        }
        if (currencyId != null) {
            uri.queryParam("currencyId", currencyId);
        }
        if (statusCode != null && !statusCode.isBlank()) {
            uri.queryParam("statusCode", statusCode);
        }
        if (withoutClient) {
            uri.queryParam("withoutClient", true);
        }
        if (withoutInvoice) {
            uri.queryParam("withoutInvoice", true);
        }
        if (linked) {
            uri.queryParam("linked", true);
        }
        if (dateFrom != null) {
            uri.queryParam("dateFrom", dateFrom);
        }
        if (dateTo != null) {
            uri.queryParam("dateTo", dateTo);
        }
        return uri.build().encode().toUriString();
    }

    /**
     * An attachment: PDF and images open in the browser, the other types download. Its content type comes from its
     * extension (never guessed), and the sandbox policy stops any script it may hold from running.
     */
    @GetMapping("/attachments/{id}")
    public ResponseEntity<Resource> previewAttachment(@PathVariable Integer id) {
        var attachment = paymentService.findAttachment(id);
        Path path = Paths.get(attachment.getPath()).toAbsolutePath().normalize();

        try {
            Resource resource = new UrlResource(path.toUri());
            if (!resource.exists() || !resource.isReadable()) {
                return ResponseEntity.notFound().build();
            }

            var type = AttachmentType.of(path.getFileName().toString());
            ContentDisposition disposition = (type.isPresent() && type.get().isInline()
                    ? ContentDisposition.inline() : ContentDisposition.attachment())
                    .filename(attachment.getName(), StandardCharsets.UTF_8).build();

            return ResponseEntity.ok()
                    .contentType(type.map(known -> MediaType.parseMediaType(known.getContentType()))
                            .orElse(MediaType.APPLICATION_OCTET_STREAM))
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                    .header("Content-Security-Policy", "sandbox")
                    .body(resource);
        } catch (IOException exception) {
            return ResponseEntity.internalServerError().build();
        }
    }

    @GetMapping("/new")
    public String create(Model model) {
        PaymentFormDto form = new PaymentFormDto();
        form.setDatePayment(LocalDate.now());
        form.setReceivedCurrencyId(currencyService.findUsd().getIdCurrency());   // USD proposed first
        model.addAttribute("payment", form);
        loadReferences(model);
        return "payment/form";
    }

    @GetMapping("/edit/{id}")
    public String edit(@PathVariable Integer id, Model model) {
        Payment payment = paymentService.findById(id);
        model.addAttribute("payment", toForm(payment));
        model.addAttribute("linked", payment.getIdLink() != null);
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
        var gpLinks = matchingService.findLinksPage(matching, gpPage);
        var histories = matchingService.findHistoryPage(id, historyPage);

        model.addAttribute("payment", payment);
        model.addAttribute("matching", matching);
        model.addAttribute("gpLinks", gpLinks);
        model.addAttribute("histories", histories);
        // Each pager keeps the page of the other table.
        model.addAttribute("gpPageBase", "/payments/view/" + id + "?historyPage=" + histories.getNumber() + "&");
        model.addAttribute("historyPageBase", "/payments/view/" + id + "?gpPage=" + gpLinks.getNumber() + "&");
        model.addAttribute("attachmentsByPayment", paymentService.findAttachmentsByPayment(matching.getPayments()));
        model.addAttribute("gpInvoices", gpInvoiceService.findAll());
        model.addAttribute("currencies", currencyService.findAll());   // "New GP invoice" dialog, USD first
        model.addAttribute("detailsForm", new PaymentDetailsFormDto());
        return "payment/view";
    }

    @PostMapping("/save")
    public String save(
            @ModelAttribute PaymentFormDto payment,
            @AuthenticationPrincipal CustomUserDetails principal,
            Model model,
            RedirectAttributes redirectAttributes) {
        // The "before" values are read before the save: the save updates the loaded payment in place.
        boolean creating = payment.getIdPayment() == null;
        try {
            Map<String, Object> before = creating ? null
                    : AuditSnapshot.payment(paymentService.findById(payment.getIdPayment()));
            Payment saved = paymentService.save(payment, principal.getId());
            auditService.record(creating ? "CREATE" : "UPDATE", "Payment", saved.getIdPayment(),
                    creating ? "Payment created" : "Payment updated",
                    before, AuditSnapshot.payment(saved), "SUCCESS", null);
            Flash.success(redirectAttributes, "Payment " + saved.getLabel() + (creating ? " created." : " updated."));
            // A new payment goes back to the list; an edited one to its view.
            return creating ? "redirect:/payments" : "redirect:/payments/view/" + saved.getIdPayment();
        } catch (BusinessException exception) {
            // Back to the form with what was typed (the attachment is chosen again) and the reason.
            model.addAttribute("payment", payment);
            Flash.error(model, exception.getMessage());
            loadReferences(model);
            return "payment/form";
        }
    }

    /** Session keys of the file waiting between its preview and its import. */
    private static final String IMPORT_FILE = "paymentImportFile";
    private static final String IMPORT_NAME = "paymentImportName";

    /** Import page: choose a CSV or Excel file. Opening it forgets a file previewed earlier. */
    @GetMapping("/import")
    public String importPage(HttpSession session) {
        session.removeAttribute(IMPORT_FILE);
        session.removeAttribute(IMPORT_NAME);
        return "payment/import";
    }

    /** Reads the chosen file without saving and shows the rows it gives; the file waits in the session. */
    @PostMapping(value = "/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public String previewImport(@RequestParam("file") MultipartFile file, HttpSession session, Model model) {
        try {
            byte[] content = file.getBytes();
            model.addAttribute("preview", csvImportService.preview(file.getOriginalFilename(), content));
            session.setAttribute(IMPORT_FILE, content);
            session.setAttribute(IMPORT_NAME, file.getOriginalFilename());
        } catch (IOException | RuntimeException exception) {
            session.removeAttribute(IMPORT_FILE);
            session.removeAttribute(IMPORT_NAME);
            Flash.error(model, importError(exception));
        }
        return "payment/import";
    }

    /**
     * Saves the payments of the chosen file, or of the previewed one when no file is chosen, writes the audit log
     * and says how many rows were taken.
     */
    @PostMapping("/import")
    public String importPayments(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @AuthenticationPrincipal CustomUserDetails principal,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        boolean chosen = file != null && !file.isEmpty();
        String name = chosen ? file.getOriginalFilename() : (String) session.getAttribute(IMPORT_NAME);
        if (!chosen && name == null) {
            Flash.error(redirectAttributes,
                    "The import cannot start: no file is chosen. Choose a CSV or Excel file first.");
            return "redirect:/payments/import";
        }
        try {
            byte[] content = chosen ? file.getBytes() : (byte[]) session.getAttribute(IMPORT_FILE);
            PaymentImportDto result = csvImportService.importFile(name, content, principal.getId());
            session.removeAttribute(IMPORT_FILE);
            session.removeAttribute(IMPORT_NAME);
            auditService.record("IMPORT", "Payment", null, "Payments imported", null, importSummary(result),
                    "SUCCESS", null);
            Flash.success(redirectAttributes, "Import done: " + count(result.getRowsRead(), "row")
                    + " read, " + count(result.getImported(), "payment") + " imported, "
                    + (result.getGpImported() + result.getGpExisting() > 0
                            ? count(result.getGpImported(), "GP invoice") + " imported ("
                              + String.format(Locale.US, "%,d", result.getGpLinked()) + " linked to payments), "
                              + count(result.getGpExisting(), "GP invoice") + " skipped (GP ID already exists), "
                            : "")
                    + count(result.getIgnored(), "row") + " ignored.");
            return "redirect:/payments";
        } catch (IOException | RuntimeException exception) {
            auditService.record("IMPORT", "Payment", null, "Payment import failed", null,
                    Map.of("file", String.valueOf(name)), "FAILURE", Map.of("error", importError(exception)));
            Flash.error(redirectAttributes, importError(exception));
            return "redirect:/payments/import";
        }
    }

    private static String count(int number, String word) {
        return String.format(Locale.US, "%,d", number) + " " + word + (number == 1 ? "" : "s");
    }

    private static Map<String, Object> importSummary(PaymentImportDto result) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("file", result.getFileName());
        summary.put("format", result.getFormat());
        summary.put("rowsRead", result.getRowsRead());
        summary.put("imported", result.getImported());
        summary.put("ignored", result.getIgnored());
        summary.put("gpInvoicesImported", result.getGpImported());
        summary.put("gpInvoicesSkipped", result.getGpExisting());
        summary.put("gpInvoicesLinked", result.getGpLinked());
        return summary;
    }

    /** Message of a file that cannot be read (a message of the service, or the reason given by the reader). */
    /** The reason of a refused import; a file that cannot be read gets this message, never a technical one. */
    private static String importError(Exception exception) {
        return exception instanceof BusinessException ? exception.getMessage()
                : "The file cannot be imported: it cannot be read. Check that it is a valid CSV or Excel file.";
    }

    /** POST (with the CSRF token), not GET: deleting a payment is not a link that can be followed by accident. */
    @PostMapping("/delete/{id}")
    public String delete(@PathVariable Integer id, RedirectAttributes redirectAttributes) {
        Payment payment = paymentService.findById(id);
        Map<String, Object> before = AuditSnapshot.payment(payment);
        String label = payment.getLabel();
        try {
            paymentService.delete(id);
            auditService.record("DELETE", "Payment", id, "Payment deleted", before, null, "SUCCESS", null);
            Flash.success(redirectAttributes, "Payment " + label + " deleted.");
        } catch (BusinessException exception) {
            Flash.error(redirectAttributes, exception.getMessage());
        }
        return "redirect:/payments";
    }

    private PaymentFormDto toForm(Payment payment) {
        PaymentFormDto form = new PaymentFormDto();
        form.setIdPayment(payment.getIdPayment());
        form.setDatePayment(payment.getDatePayment().toLocalDate());
        if (payment.getClient() != null) {
            form.setClientId(payment.getClient().getIdClient());
        }
        form.setDescription(payment.getDescription());
        form.setInvoiceAmount(payment.getInvoiceAmount());
        if (payment.getInvoiceCurrency() != null) {
            form.setInvoiceCurrencyId(payment.getInvoiceCurrency().getIdCurrency());
        }
        form.setWhtAmount(payment.getWhtAmount());
        form.setReceivedAmount(payment.getReceivedAmount());
        form.setReceivedCurrencyId(payment.getReceivedCurrency().getIdCurrency());
        return form;
    }

    private void loadReferences(Model model) {
        model.addAttribute("clients", clientService.findAll());
        // Received currency: the currencies of the two banks only (USD, ZAR).
        model.addAttribute("currencies", currencyService.findReceivedCurrencies());
        // Invoice currency: any currency.
        model.addAttribute("invoiceCurrencies", currencyService.findAll());
    }
}
