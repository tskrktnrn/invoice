package sa.datamine.invoice.service;

import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Country;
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

    public long count() {
        return clientRepository.count();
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
                .orElseThrow(() -> new NoSuchElementException("Client not found"));
    }

    public Client save(Client client) {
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