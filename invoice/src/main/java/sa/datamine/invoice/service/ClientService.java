package sa.datamine.invoice.service;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Country;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.FieldException;
import sa.datamine.invoice.exception.NotFoundException;
import sa.datamine.invoice.repository.ClientRepository;
import sa.datamine.invoice.repository.CountryRepository;

@Service
@RequiredArgsConstructor
public class ClientService {

    /** Rows per page of the client list. */
    public static final int LIST_PAGE_SIZE = 10;

    private final ClientRepository clientRepository;
    private final CountryRepository countryRepository;

    public List<Client> findAll() {
        return clientRepository.findAll();
    }

    /**
     * One page of the clients whose name contains the first text OR whose account number contains the
     * second one (a blank text is ignored; both blank = all clients), in the given country (null = any).
     */
    public Page<Client> findPage(String name, String account, Integer countryId, int page) {
        String namePattern = PageSupport.containsPattern(name);
        String accountPattern = PageSupport.containsPattern(account);
        return PageSupport.query(page, LIST_PAGE_SIZE,
                pageable -> clientRepository.search(namePattern, accountPattern, countryId, pageable));
    }

    public Client findById(Integer id) {
        return clientRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Client"));
    }

    /** Name and country are required; the texts fit their columns; an account number belongs to one client. */
    public Client save(Client client) {
        if (client.getName() == null || client.getName().isBlank()) {
            throw new BusinessException("Client is required.");
        }
        if (client.getCountry() == null || client.getCountry().getIdCountry() == null) {
            throw new BusinessException("Country is required.");
        }
        PaymentService.checkLength(client.getName(), 150, "Client");
        PaymentService.checkLength(client.getAccountNumber(), 100, "Account number");
        PaymentService.checkLength(client.getBillingAddress(), 500, "Billing address");
        if (client.getAccountNumber() != null) {
            clientRepository.findFirstByAccountNumberIgnoreCase(client.getAccountNumber())
                    .filter(other -> !other.getIdClient().equals(client.getIdClient()))
                    .ifPresent(other -> {
                        throw new FieldException("accountNumber", "Account number " + client.getAccountNumber()
                                + " cannot be used: client " + other.getName() + " already has it."
                                + " Use another account number or edit that client.");
                    });
        }
        return clientRepository.save(client);
    }

    /** Flushed here so that a client still used by payments fails now (DataIntegrityViolationException). */
    @Transactional
    public void delete(Integer id) {
        clientRepository.deleteById(id);
        clientRepository.flush();
    }

    public List<Country> getCountries() {
        return countryRepository.findAllByOrderByNameAsc();
    }
}