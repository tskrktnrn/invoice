package sa.datamine.invoice.service;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Map;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.time.LocalDateTime;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.entity.SpreadsheetAttachments;
import sa.datamine.invoice.entity.SpreadsheetHistory;
import sa.datamine.invoice.entity.SpreadsheetStatus;
import sa.datamine.invoice.repository.ClientRepository;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.SpreadsheetRepository;
import sa.datamine.invoice.dto.SpreadsheetFormDto;
import sa.datamine.invoice.repository.SpreadsheetAttachmentsRepository;
import sa.datamine.invoice.repository.SpreadsheetDetailsRepository;
import sa.datamine.invoice.repository.SpreadsheetHistoryRepository;
import sa.datamine.invoice.repository.SpreadsheetStatusRepository;

@Service
@RequiredArgsConstructor
@Transactional
public class SpreadsheetService {

    /** Rows per page of the spreadsheet list. */
    public static final int LIST_PAGE_SIZE = 10;

    private final SpreadsheetRepository spreadsheetRepository;
    private final ClientRepository clientRepository;
    private final CurrencyRepository currencyRepository;
    private final SpreadsheetAttachmentsRepository attachmentsRepository;
    private final SpreadsheetDetailsRepository detailsRepository;
    private final SpreadsheetHistoryRepository historyRepository;
    private final SpreadsheetStatusRepository statusRepository;
    private final SpreadsheetMatchingService matchingService;

    @Value("${invoice.upload-dir:uploads}")
    private String uploadDirectory;

    public List<Spreadsheet> findAll() {
        return spreadsheetRepository.findAll();
    }

    /** One page of the spreadsheet list, filtered by the selected clients and countries (empty = all). */
    @Transactional(readOnly = true)
    public Page<Spreadsheet> search(List<Integer> clientIds, List<Integer> countryIds,
                                    String statusCode,
                                    LocalDateTime dateFrom, LocalDateTime dateTo, int page) {
        boolean filterClients = clientIds != null && !clientIds.isEmpty();
        boolean filterCountries = countryIds != null && !countryIds.isEmpty();
        List<Integer> clients = filterClients ? clientIds : List.of(-1);
        List<Integer> countries = filterCountries ? countryIds : List.of(-1);
        String status = statusCode == null || statusCode.isBlank() ? null : statusCode;

        return PageSupport.query(page, LIST_PAGE_SIZE, pageable -> spreadsheetRepository.search(
                filterClients, clients, filterCountries, countries,
                status, dateFrom, dateTo, pageable));
    }

    public List<SpreadsheetStatus> findStatuses() {
        return statusRepository.findAll();
    }

    public Spreadsheet findById(Integer id) {
        return spreadsheetRepository.findByIdWithRelations(id)
                .orElseThrow(() ->
                        new NoSuchElementException("Payment not found"));
    }

    public Map<Integer, SpreadsheetHistory> findLatestHistoryBySpreadsheet(List<Spreadsheet> spreadsheets) {
        Map<Integer, SpreadsheetHistory> histories = new HashMap<>();
        for (Spreadsheet spreadsheet : spreadsheets) {
            historyRepository.findFirstBySpreadsheet_IdSpreadsheetOrderByDateAddDescIdSpreadsheetHistoryDesc(
                    spreadsheet.getIdSpreadsheet())
                    .ifPresent(history -> histories.put(spreadsheet.getIdSpreadsheet(), history));
        }
        return histories;
    }

    public List<SpreadsheetAttachments> findAttachments(Integer idSpreadsheet) {
        return attachmentsRepository.findBySpreadsheet_IdSpreadsheetOrderByDateAddDesc(idSpreadsheet);
    }

    public Map<Integer, List<SpreadsheetAttachments>> findAttachmentsBySpreadsheet(List<Spreadsheet> spreadsheets) {
        Map<Integer, List<SpreadsheetAttachments>> attachments = new HashMap<>();
        for (Spreadsheet spreadsheet : spreadsheets) {
            attachments.put(spreadsheet.getIdSpreadsheet(),
                    attachmentsRepository.findBySpreadsheet_IdSpreadsheetOrderByDateAddDesc(
                            spreadsheet.getIdSpreadsheet()));
        }
        return attachments;
    }

    public SpreadsheetAttachments findAttachment(Integer id) {
        return attachmentsRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Attachment not found"));
    }

    public Spreadsheet save(SpreadsheetFormDto form, Integer userId) {
        boolean creating = form.getIdSpreadsheet() == null;
        if (creating && (form.getAttachment() == null || form.getAttachment().isEmpty())) {
            throw new IllegalArgumentException("An attachment is required when creating a payment");
        }
        if (form.getDateAdd() == null) {
            throw new IllegalArgumentException("Creation date is required");
        }

        Spreadsheet spreadsheet = creating
                ? new Spreadsheet()
                : findById(form.getIdSpreadsheet());

        spreadsheet.setClient(clientRepository.findById(form.getClientId())
            .orElseThrow(() -> new NoSuchElementException("Client not found")));
        spreadsheet.setInvoiceCurrency(currencyRepository.findByCode("USD")
            .orElseThrow(() -> new RuntimeException("USD currency not found")));
        spreadsheet.setReceivedCurrency(form.getReceivedCurrencyId() == null
            ? null
            : currencyRepository.findById(form.getReceivedCurrencyId())
                .orElseThrow(() -> new IllegalArgumentException("Received currency not found")));
        // The banks receive in USD or in ZAR only.
        if (spreadsheet.getReceivedCurrency() != null
                && !CurrencyService.RECEIVED_CODES.contains(spreadsheet.getReceivedCurrency().getCode().toUpperCase())) {
            throw new IllegalArgumentException("The received currency must be "
                    + String.join(" or ", CurrencyService.RECEIVED_CODES));
        }
        spreadsheet.setDescription(form.getDescription());
        spreadsheet.setInvoiceId(form.getInvoiceId());
        spreadsheet.setInvoiceAmount(form.getInvoiceAmount());
        spreadsheet.setReceivedAmount(form.getReceivedAmount());
        spreadsheet.setDateAdd(form.getDateAdd());

        if ((form.getReceivedAmount() == null) != (form.getReceivedCurrencyId() == null)) {
            throw new IllegalArgumentException("Received amount and currency must be supplied together");
        }

        Spreadsheet savedSpreadsheet = spreadsheetRepository.save(spreadsheet);
        Path storedPath = null;

        try {
            if (form.getAttachment() != null && !form.getAttachment().isEmpty()) {
                storedPath = storeAttachment(form.getAttachment());

                SpreadsheetAttachments attachment = new SpreadsheetAttachments();
                attachment.setSpreadsheet(savedSpreadsheet);
                attachment.setName(form.getAttachment().getOriginalFilename());
                attachment.setPath(storedPath.toString());
                attachmentsRepository.save(attachment);
            }

            // New spreadsheet: no GP link yet, so NOT MATCHED. Edit: received amount may change the whole group.
            Integer id = savedSpreadsheet.getIdSpreadsheet();
            matchingService.recordHistory(matchingService.loadGroup(id).getSpreadsheetIds(), id, null, false,
                    form.getNote(), userId);

            return savedSpreadsheet;
        } catch (IOException | RuntimeException exception) {
            if (storedPath != null) {
                try {
                    Files.deleteIfExists(storedPath);
                } catch (IOException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            throw exception instanceof RuntimeException runtimeException
                    ? runtimeException
                    : new IllegalStateException("Unable to store the attachment", exception);
        }
    }

    private Path storeAttachment(org.springframework.web.multipart.MultipartFile attachment)
            throws IOException {
        Path directory = Paths.get(uploadDirectory).toAbsolutePath().normalize();
        Files.createDirectories(directory);

        String originalName = attachment.getOriginalFilename() == null
                ? "attachment"
                : Paths.get(attachment.getOriginalFilename()).getFileName().toString();
        String extension = originalName.contains(".")
                ? originalName.substring(originalName.lastIndexOf('.'))
                : "";
        Path target = directory.resolve(UUID.randomUUID() + extension).normalize();

        if (!target.getParent().equals(directory)) {
            throw new IOException("Invalid attachment path");
        }

        Files.copy(attachment.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
        return target;
    }

    public void delete(Integer id, Integer userId) {
        Set<Integer> linked = new HashSet<>(matchingService.loadGroup(id).getSpreadsheetIds());
        linked.remove(id);

        historyRepository.deleteBySpreadsheet_IdSpreadsheet(id);
        attachmentsRepository.deleteBySpreadsheet_IdSpreadsheet(id);
        detailsRepository.deleteBySpreadsheet_IdSpreadsheet(id);
        spreadsheetRepository.deleteById(id);
        spreadsheetRepository.flush();

        // Spreadsheets that were matched with the deleted one get their status recalculated.
        if (!linked.isEmpty()) {
            matchingService.recordHistory(linked, null, null, false, null, userId);
        }
    }
}