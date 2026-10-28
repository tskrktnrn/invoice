package sa.datamine.invoice.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.springframework.stereotype.Controller;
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

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.SpreadsheetFormDto;
import sa.datamine.invoice.service.ClientService;
import sa.datamine.invoice.service.CurrencyService;
import sa.datamine.invoice.service.SpreadsheetService;

@Controller
@RequestMapping("/spreadsheets")
@RequiredArgsConstructor
public class SpreadsheetController {

    private final SpreadsheetService spreadsheetService;
    private final ClientService clientService;
    private final CurrencyService currencyService;

    @GetMapping
        public String list(
                        @RequestParam(required = false) String clientName,
                        @RequestParam(required = false) String statusCode,
                        @RequestParam(required = false) BigDecimal minAmount,
                        @RequestParam(required = false) BigDecimal maxAmount,
                        @RequestParam(required = false) LocalDate dateFrom,
                        @RequestParam(required = false) LocalDate dateTo,
                        Model model) {

                var spreadsheets = spreadsheetService.search(
                                clientName, statusCode, minAmount, maxAmount,
                                dateFrom == null ? null : dateFrom.atStartOfDay(),
                                dateTo == null ? null : dateTo.plusDays(1).atStartOfDay());

        model.addAttribute(
                "spreadsheets",
                spreadsheets
        );
        model.addAttribute("latestHistoryBySpreadsheet",
                spreadsheetService.findLatestHistoryBySpreadsheet(spreadsheets));
        model.addAttribute("attachmentsBySpreadsheet",
                spreadsheetService.findAttachmentsBySpreadsheet(spreadsheets));
        model.addAttribute("statuses", spreadsheetService.findStatuses());
        model.addAttribute("clientName", clientName);
        model.addAttribute("statusCode", statusCode);
        model.addAttribute("minAmount", minAmount);
        model.addAttribute("maxAmount", maxAmount);
        model.addAttribute("dateFrom", dateFrom);
        model.addAttribute("dateTo", dateTo);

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
        form.setInvoiceCurrencyId(currencyService.findUsd().getIdCurrency());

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
        public String view(@PathVariable Integer id, Model model) {
                model.addAttribute("spreadsheet", spreadsheetService.findById(id));
                        model.addAttribute("history", spreadsheetService.findLatestHistory(id));
                        model.addAttribute("attachments", spreadsheetService.findAttachments(id));
                return "spreadsheet/view";
        }

    @PostMapping("/save")
    public String save(
            @ModelAttribute SpreadsheetFormDto spreadsheet
    ) {

        spreadsheetService.save(spreadsheet);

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
                form.setInvoiceCurrencyId(spreadsheet.getInvoiceCurrency().getIdCurrency());
                form.setReceivedAmount(spreadsheet.getReceivedAmount());
                if (spreadsheet.getReceivedCurrency() != null) {
                        form.setReceivedCurrencyId(spreadsheet.getReceivedCurrency().getIdCurrency());
                }
                return form;
        }

    @GetMapping("/delete/{id}")
    public String delete(
            @PathVariable Integer id
    ) {

        spreadsheetService.delete(id);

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
    }
}