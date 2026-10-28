package sa.datamine.invoice.service;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.entity.SpreadsheetAttachments;
import sa.datamine.invoice.entity.SpreadsheetHistory;
import sa.datamine.invoice.entity.SpreadsheetStatus;
import sa.datamine.invoice.repository.AppUserRepository;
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

    private final SpreadsheetRepository spreadsheetRepository;
    private final ClientRepository clientRepository;
    private final CurrencyRepository currencyRepository;
    private final SpreadsheetAttachmentsRepository attachmentsRepository;
    private final SpreadsheetDetailsRepository detailsRepository;
    private final SpreadsheetHistoryRepository historyRepository;
    private final SpreadsheetStatusRepository statusRepository;
    private final AppUserRepository appUserRepository;

    @Value("${invoice.upload-dir:uploads}")
    private String uploadDirectory;

    public List<Spreadsheet> findAll() {
        return spreadsheetRepository.findAll();
    }

    public List<Spreadsheet> search(String clientName,
                                    String statusCode, java.math.BigDecimal minAmount,
                                    java.math.BigDecimal maxAmount,
                                    LocalDateTime dateFrom, LocalDateTime dateTo) {
        return spreadsheetRepository.search(
                clientName == null || clientName.isBlank() ? null : clientName.trim(),
                statusCode == null || statusCode.isBlank() ? null : statusCode,
                minAmount,
                maxAmount,
                dateFrom,
                dateTo);
    }

    public List<SpreadsheetStatus> findStatuses() {
        return statusRepository.findAll();
    }

    public Spreadsheet findById(Integer id) {
        return spreadsheetRepository.findByIdWithRelations(id)
                .orElseThrow(() ->
                        new RuntimeException("Spreadsheet not found"));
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

    public SpreadsheetHistory findLatestHistory(Integer idSpreadsheet) {
        return historyRepository
                .findFirstBySpreadsheet_IdSpreadsheetOrderByDateAddDescIdSpreadsheetHistoryDesc(idSpreadsheet)
                .orElse(null);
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
                .orElseThrow(() -> new RuntimeException("Attachment not found"));
    }

    public Spreadsheet save(SpreadsheetFormDto form) {
        boolean creating = form.getIdSpreadsheet() == null;
        if (creating && (form.getAttachment() == null || form.getAttachment().isEmpty())) {
            throw new IllegalArgumentException("An attachment is required when creating an invoice");
        }
        if (form.getDateAdd() == null) {
            throw new IllegalArgumentException("Creation date is required");
        }

        Spreadsheet spreadsheet = creating
                ? new Spreadsheet()
                : findById(form.getIdSpreadsheet());

        spreadsheet.setClient(clientRepository.findById(form.getClientId())
            .orElseThrow(() -> new RuntimeException("Client not found")));
        spreadsheet.setInvoiceCurrency(currencyRepository.findById(form.getInvoiceCurrencyId())
            .orElseThrow(() -> new RuntimeException("Invoice currency not found")));
        spreadsheet.setReceivedCurrency(form.getReceivedCurrencyId() == null
            ? null
            : currencyRepository.findById(form.getReceivedCurrencyId())
                .orElseThrow(() -> new RuntimeException("Received currency not found")));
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

            // Fix this to use the current user instead of the first user in the database
            SpreadsheetStatus status = statusFor(savedSpreadsheet);
            SpreadsheetHistory history = new SpreadsheetHistory();
            history.setSpreadsheet(savedSpreadsheet);
            history.setSpreadsheetStatus(status);
            history.setUser(appUserRepository.findFirstByOrderByIdUserAsc()
                    .orElseThrow(() -> new IllegalStateException("No application user is available")));
            history.setNote(form.getNote());
            historyRepository.save(history);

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

    private SpreadsheetStatus statusFor(Spreadsheet spreadsheet) {
        String code = spreadsheet.getReceivedAmount() != null
                && spreadsheet.getReceivedAmount().compareTo(spreadsheet.getInvoiceAmount()) >= 0
                ? "COMPLETED"
                : "PARTIAL";

        return statusRepository.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("Spreadsheet status not found: " + code));
    }

    public void delete(Integer id) {
        historyRepository.deleteBySpreadsheet_IdSpreadsheet(id);
        attachmentsRepository.deleteBySpreadsheet_IdSpreadsheet(id);
        detailsRepository.deleteBySpreadsheet_IdSpreadsheet(id);
        spreadsheetRepository.deleteById(id);
    }
}