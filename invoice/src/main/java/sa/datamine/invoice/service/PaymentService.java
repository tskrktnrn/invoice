package sa.datamine.invoice.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.PaymentFormDto;
import sa.datamine.invoice.entity.Payment;
import sa.datamine.invoice.entity.PaymentAttachments;
import sa.datamine.invoice.entity.PaymentHistory;
import sa.datamine.invoice.entity.PaymentStatus;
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

    public List<Payment> findAll() {
        return paymentRepository.findAll();
    }

    /** One page of the payment list, filtered by the selected clients and countries (empty = all). */
    @Transactional(readOnly = true)
    public Page<Payment> search(List<Integer> clientIds, List<Integer> countryIds,
                                    String statusCode,
                                    LocalDateTime dateFrom, LocalDateTime dateTo, int page) {
        boolean filterClients = clientIds != null && !clientIds.isEmpty();
        boolean filterCountries = countryIds != null && !countryIds.isEmpty();
        List<Integer> clients = filterClients ? clientIds : List.of(-1);
        List<Integer> countries = filterCountries ? countryIds : List.of(-1);
        String status = statusCode == null || statusCode.isBlank() ? null : statusCode;

        return PageSupport.query(page, LIST_PAGE_SIZE, pageable -> paymentRepository.search(
                filterClients, clients, filterCountries, countries,
                status, dateFrom, dateTo, pageable));
    }

    public List<PaymentStatus> findStatuses() {
        return statusRepository.findAll();
    }

    public Payment findById(Integer id) {
        return paymentRepository.findByIdWithRelations(id)
                .orElseThrow(() ->
                        new NoSuchElementException("Payment not found"));
    }

    /** Current status (latest history entry) of each payment of a list page, in one query. */
    public Map<Integer, PaymentHistory> findLatestHistoryByPayment(List<Payment> payments) {
        if (payments.isEmpty()) {
            return Map.of();
        }
        return historyRepository.findLatestByPaymentIds(ids(payments)).stream()
                .collect(Collectors.toMap(history -> history.getPayment().getIdPayment(), Function.identity()));
    }

    public List<PaymentAttachments> findAttachments(Integer idPayment) {
        return attachmentsRepository.findByPayment_IdPaymentOrderByDateAddDesc(idPayment);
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
                .orElseThrow(() -> new NoSuchElementException("Attachment not found"));
    }

    private static void checkNotNegative(BigDecimal amount, String name) {
        if (amount != null && amount.signum() < 0) {
            throw new IllegalArgumentException(name + " cannot be negative");
        }
    }

    public Payment save(PaymentFormDto form, Integer userId) {
        boolean creating = form.getIdPayment() == null;
        if (creating && (form.getAttachment() == null || form.getAttachment().isEmpty())) {
            throw new IllegalArgumentException("An attachment is required when creating a payment");
        }
        if (form.getDatePayment() == null) {
            throw new IllegalArgumentException("Payment date is required");
        }
        if (form.getReceivedAmount() == null || form.getReceivedCurrencyId() == null) {
            throw new IllegalArgumentException("Amount received and its currency are required");
        }

        Payment payment = creating
                ? new Payment()
                : findById(form.getIdPayment());

        if (form.getClientId() == null) {
            throw new IllegalArgumentException("Client is required");
        }
        payment.setClient(clientRepository.findById(form.getClientId())
            .orElseThrow(() -> new IllegalArgumentException("Client not found")));
        // Invoice: any currency, optional, but amount and currency go together.
        if ((form.getInvoiceAmount() == null) != (form.getInvoiceCurrencyId() == null)) {
            throw new IllegalArgumentException("Invoice amount and currency must be supplied together");
        }
        payment.setInvoiceCurrency(form.getInvoiceCurrencyId() == null
            ? null
            : currencyRepository.findById(form.getInvoiceCurrencyId())
                .orElseThrow(() -> new IllegalArgumentException("Invoice currency not found")));
        payment.setReceivedCurrency(currencyRepository.findById(form.getReceivedCurrencyId())
                .orElseThrow(() -> new IllegalArgumentException("Received currency not found")));
        // The banks receive in USD or in ZAR only.
        if (!CurrencyService.RECEIVED_CODES.contains(payment.getReceivedCurrency().getCode().toUpperCase())) {
            throw new IllegalArgumentException("The received currency must be "
                    + String.join(" or ", CurrencyService.RECEIVED_CODES));
        }
        checkNotNegative(form.getInvoiceAmount(), "Invoice amount");
        checkNotNegative(form.getReceivedAmount(), "Received amount");
        checkNotNegative(form.getWhtAmount(), "WHT");
        payment.setDescription(form.getDescription() == null || form.getDescription().isBlank()
            ? null : form.getDescription().trim());
        payment.setInvoiceAmount(form.getInvoiceAmount());
        payment.setReceivedAmount(form.getReceivedAmount());
        payment.setWhtAmount(form.getWhtAmount());
        payment.setDatePayment(form.getDatePayment());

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

            // New payment: no GP link yet, so NOT MATCHED. Edit: received amount may change the whole group.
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
                    : new IllegalStateException("Unable to store the attachment", exception);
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

    public void delete(Integer id, Integer userId) {
        Set<Integer> linked = new HashSet<>(matchingService.loadGroup(id).getPaymentIds());
        linked.remove(id);

        historyRepository.deleteByPayment_IdPayment(id);
        attachmentsRepository.deleteByPayment_IdPayment(id);
        detailsRepository.deleteByPayment_IdPayment(id);
        paymentRepository.deleteById(id);
        paymentRepository.flush();

        // Payments that were matched with the deleted one get their status recalculated.
        if (!linked.isEmpty()) {
            matchingService.recordHistory(linked, null, null, false, null, userId);
        }
    }
}