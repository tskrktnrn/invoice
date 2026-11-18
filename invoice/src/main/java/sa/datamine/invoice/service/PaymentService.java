package sa.datamine.invoice.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.PaymentFormDto;
import sa.datamine.invoice.dto.PaymentGroupDto;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentAttachments;
import sa.datamine.invoice.entity.PaymentHistory;
import sa.datamine.invoice.entity.PaymentStatus;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.NotFoundException;
import sa.datamine.invoice.repository.ClientRepository;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.PaymentAttachmentsRepository;
import sa.datamine.invoice.repository.PaymentDetailsRepository;
import sa.datamine.invoice.repository.PaymentHistoryRepository;
import sa.datamine.invoice.repository.PaymentRepository;
import sa.datamine.invoice.repository.PaymentStatusRepository;

@Service
@RequiredArgsConstructor
@Transactional
public class PaymentService {

    /** Rows per page of the payment list. */
    public static final int LIST_PAGE_SIZE = 10;

    private final PaymentRepository paymentRepository;
    private final ClientRepository clientRepository;
    private final CurrencyRepository currencyRepository;
    private final PaymentAttachmentsRepository attachmentsRepository;
    private final PaymentDetailsRepository detailsRepository;
    private final PaymentHistoryRepository historyRepository;
    private final PaymentStatusRepository statusRepository;
    private final PaymentMatchingService matchingService;

    @Value("${invoice.upload-dir:uploads}")
    private String uploadDirectory;

    /**
     * One page of the payment list, filtered by the selected clients and countries (empty = all). A row is a payment
     * alone, or the payments linked together: shown when one of them matches the filters, with all of them.
     */
    @Transactional(readOnly = true)
    public Page<PaymentGroupDto> search(List<Integer> clientIds, List<Integer> countryIds, Integer currencyId,
                                        String statusCode, boolean withoutClient, boolean withoutInvoice,
                                        boolean linked, LocalDateTime dateFrom, LocalDateTime dateTo,
                                        int page) {
        boolean filterClients = clientIds != null && !clientIds.isEmpty();
        boolean filterCountries = countryIds != null && !countryIds.isEmpty();
        List<Integer> clients = filterClients ? clientIds : List.of(-1);
        List<Integer> countries = filterCountries ? countryIds : List.of(-1);
        String status = statusCode == null || statusCode.isBlank() ? null : statusCode;

        Page<Integer> keys = PageSupport.query(page, LIST_PAGE_SIZE, pageable -> paymentRepository.searchRowKeys(
                filterClients, clients, filterCountries, countries, currencyId,
                status, withoutClient, withoutInvoice, linked, dateFrom, dateTo, pageable));
        Map<Integer, List<Payment>> rows = keys.isEmpty() ? Map.of()
                : paymentRepository.findByRowKeys(keys.getContent()).stream().collect(Collectors.groupingBy(
                        payment -> payment.getIdLink() == null ? payment.getIdPayment() : -payment.getIdLink()));
        return keys.map(key -> new PaymentGroupDto(key < 0 ? -key : null, rows.get(key)));
    }

    public List<PaymentStatus> findStatuses() {
        return statusRepository.findAll();
    }

    public Payment findById(Integer id) {
        return paymentRepository.findWithRelationsByIdPayment(id)
                .orElseThrow(() ->
                        new NotFoundException("Payment"));
    }

    /** Current status (latest history entry) of each payment of a list page, in one query. */
    public Map<Integer, PaymentHistory> findLatestHistoryByPayment(List<Payment> payments) {
        if (payments.isEmpty()) {
            return Map.of();
        }
        return historyRepository.findLatestByPaymentIds(ids(payments)).stream()
                .collect(Collectors.toMap(history -> history.getPayment().getIdPayment(), Function.identity()));
    }

    /** Attachments of each payment of a list page, newest first, in one query. */
    public Map<Integer, List<PaymentAttachments>> findAttachmentsByPayment(List<Payment> payments) {
        if (payments.isEmpty()) {
            return Map.of();
        }
        return attachmentsRepository.findByPayment_IdPaymentInOrderByDateAddDesc(ids(payments)).stream()
                .collect(Collectors.groupingBy(attachment -> attachment.getPayment().getIdPayment()));
    }

    private static List<Integer> ids(List<Payment> payments) {
        return payments.stream().map(Payment::getIdPayment).toList();
    }

    public PaymentAttachments findAttachment(Integer id) {
        return attachmentsRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Attachment"));
    }

    private static void checkNotNegative(BigDecimal amount, String name) {
        if (amount != null && amount.signum() < 0) {
            throw new BusinessException(name + " cannot be negative.");
        }
        checkDigits(amount, name);
    }

    /** An amount fits DECIMAL(18, 2): at most 16 digits before the point and 2 after (null is accepted). */
    static void checkDigits(BigDecimal amount, String name) {
        if (amount != null && (amount.scale() > 2 || amount.precision() - amount.scale() > 16)) {
            throw new BusinessException(name + " must have at most 16 digits and 2 decimals.");
        }
    }

    /** A text fits its column (null is accepted). */
    static void checkLength(String text, int max, String name) {
        if (text != null && text.length() > max) {
            throw new BusinessException(name + " cannot exceed " + max + " characters.");
        }
    }

    public Payment save(PaymentFormDto form, Integer userId) {
        boolean creating = form.getIdPayment() == null;
        if (creating && (form.getAttachment() == null || form.getAttachment().isEmpty())) {
            throw new BusinessException("Attachment is required for a new payment.");
        }
        if (form.getAttachment() != null && !form.getAttachment().isEmpty()) {
            checkAttachment(form.getAttachment());
        }
        if (form.getDatePayment() == null) {
            throw new BusinessException("Payment date is required.");
        }
        if (form.getReceivedAmount() == null || form.getReceivedCurrencyId() == null) {
            throw new BusinessException("Amount received and its currency are required.");
        }

        Payment payment = creating
                ? new Payment()
                : findById(form.getIdPayment());

        // A new payment needs its client; an existing one may still have none (imported payment).
        if (form.getClientId() == null && creating) {
            throw new BusinessException("Client is required.");
        }
        payment.setClient(form.getClientId() == null ? null : clientRepository.findById(form.getClientId())
            .orElseThrow(() -> new BusinessException("Client not found: choose a client in the list.")));
        // Invoice: any currency, optional, but amount and currency go together.
        if ((form.getInvoiceAmount() == null) != (form.getInvoiceCurrencyId() == null)) {
            throw new BusinessException("Invoice amount and its currency go together: fill both or leave both empty.");
        }
        payment.setInvoiceCurrency(form.getInvoiceCurrencyId() == null
            ? null
            : currencyRepository.findById(form.getInvoiceCurrencyId())
                .orElseThrow(() -> new BusinessException(
                        "Invoice currency not found: choose a currency in the list.")));
        payment.setReceivedCurrency(currencyRepository.findById(form.getReceivedCurrencyId())
                .orElseThrow(() -> new BusinessException(
                        "Currency received not found: choose a currency in the list.")));
        // The banks receive in USD or in ZAR only.
        if (!CurrencyService.RECEIVED_CODES.contains(payment.getReceivedCurrency().getCode().toUpperCase())) {
            throw new BusinessException("Currency received must be "
                    + String.join(" or ", CurrencyService.RECEIVED_CODES)
                    + ": the banks receive in these currencies only.");
        }
        checkNotNegative(form.getInvoiceAmount(), "Invoice amount");
        checkNotNegative(form.getReceivedAmount(), "Amount received");
        checkNotNegative(form.getWhtAmount(), "WHT");
        if (form.getDescription() == null || form.getDescription().isBlank()) {
            throw new BusinessException("Description is required.");
        }
        payment.setDescription(form.getDescription().trim());
        checkLength(payment.getDescription(), 500, "Description");
        payment.setInvoiceAmount(form.getInvoiceAmount());
        payment.setReceivedAmount(form.getReceivedAmount());
        payment.setWhtAmount(form.getWhtAmount());
        // The screens give a day: an existing payment keeps its time when its day does not change.
        LocalDateTime current = payment.getDatePayment();
        payment.setDatePayment(current != null && current.toLocalDate().equals(form.getDatePayment())
            ? current : form.getDatePayment().atStartOfDay());
        if (payment.getIdLink() != null) {
            // The payments linked together have one client, or clients linked together: the others never change.
            PaymentGroupDto group = new PaymentGroupDto(payment.getIdLink(),
                    paymentRepository.findByIdLinkOrderByDatePaymentAscIdPaymentAsc(payment.getIdLink()));
            if (!group.isClientsCompatible()) {
                throw new BusinessException("Payment not saved: its client is not linked with the clients of the "
                        + "payments linked with it (" + group.getClientNames() + "). "
                        + "Choose a linked client, or unlink the payment first.");
            }
        }

        Payment savedPayment = paymentRepository.save(payment);
        Path storedPath = null;

        try {
            if (form.getAttachment() != null && !form.getAttachment().isEmpty()) {
                storedPath = storeAttachment(form.getAttachment());

                PaymentAttachments attachment = new PaymentAttachments();
                attachment.setPayment(savedPayment);
                attachment.setName(form.getAttachment().getOriginalFilename());
                attachment.setPath(storedPath.toString());
                attachmentsRepository.save(attachment);
            }

            // New payment: no GP link yet, so NOT MATCHED. Edit: the invoice amount may change the group status.
            Integer id = savedPayment.getIdPayment();
            matchingService.recordHistory(matchingService.loadGroup(id).getPaymentIds(), id, null, false,
                    form.getNote(), userId);

            return savedPayment;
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
                    : new BusinessException("The payment could not be saved: the attachment could not be stored"
                            + " on the server. Try again, and tell an administrator if it continues.", exception);
        }
    }

    /** Only the accepted types (AttachmentType), and the content must be of the type its extension gives. */
    private static void checkAttachment(MultipartFile attachment) {
        AttachmentType type = AttachmentType.of(attachment.getOriginalFilename()).orElseThrow(() ->
                new BusinessException("The attachment cannot be saved: its type is not accepted."
                        + " Choose a " + AttachmentType.ACCEPTED + " file."));
        byte[] head;
        try (InputStream content = attachment.getInputStream()) {
            head = content.readNBytes(AttachmentType.HEAD_LENGTH);
        } catch (IOException exception) {
            throw new BusinessException("The attachment cannot be saved: it cannot be read. Choose the file again.",
                    exception);
        }
        if (!type.matches(head)) {
            throw new BusinessException("The attachment cannot be saved: its content is not a real " + type
                    + " file. Choose another file.");
        }
    }

    private Path storeAttachment(MultipartFile attachment) throws IOException {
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

    /**
     * A payment linked to others is not deleted: it is unlinked first, in its view. The files of its attachments
     * are deleted from the upload folder once the deletion is committed (a rollback keeps them).
     */
    public void delete(Integer id) {
        Payment payment = findById(id);
        if (payment.getIdLink() != null) {
            throw new BusinessException("Payment " + payment.getLabel()
                    + " cannot be deleted: it is linked to other payments. Unlink it in its view first.");
        }
        List<Path> files = attachmentsRepository.findByPayment_IdPaymentInOrderByDateAddDesc(List.of(id)).stream()
                .map(attachment -> Paths.get(attachment.getPath())).toList();
        historyRepository.deleteByPayment_IdPayment(id);
        attachmentsRepository.deleteByPayment_IdPayment(id);
        detailsRepository.deleteByPayment_IdPayment(id);
        paymentRepository.delete(payment);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                files.forEach(PaymentService::deleteFile);
            }
        });
    }

    /** A file that cannot be deleted (already gone, locked) stays in the upload folder: the payment is deleted. */
    private static void deleteFile(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException exception) {
            // Nothing else to do: the row of the attachment is already deleted.
        }
    }
}