package sa.datamine.invoice.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Spreadsheet;
import sa.datamine.invoice.repository.ClientRepository;
import sa.datamine.invoice.repository.CurrencyRepository;
import sa.datamine.invoice.repository.SpreadsheetRepository;
import sa.datamine.invoice.dto.SpreadsheetFormDto;
import sa.datamine.invoice.repository.SpreadsheetAttachmentsRepository;
import sa.datamine.invoice.repository.SpreadsheetDetailsRepository;
import sa.datamine.invoice.repository.SpreadsheetHistoryRepository;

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

    public List<Spreadsheet> findAll() {
        return spreadsheetRepository.findAll();
    }

    public Spreadsheet findById(Integer id) {
        return spreadsheetRepository.findByIdWithRelations(id)
                .orElseThrow(() ->
                        new RuntimeException("Spreadsheet not found"));
    }

        public Spreadsheet save(SpreadsheetFormDto form) {
        Spreadsheet spreadsheet = form.getIdSpreadsheet() == null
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

        if ((form.getReceivedAmount() == null) != (form.getReceivedCurrencyId() == null)) {
            throw new IllegalArgumentException("Received amount and currency must be supplied together");
        }

        return spreadsheetRepository.save(spreadsheet);
    }

    public void delete(Integer id) {
        historyRepository.deleteBySpreadsheet_IdSpreadsheet(id);
        attachmentsRepository.deleteBySpreadsheet_IdSpreadsheet(id);
        detailsRepository.deleteBySpreadsheet_IdSpreadsheet(id);
        spreadsheetRepository.deleteById(id);
    }
}