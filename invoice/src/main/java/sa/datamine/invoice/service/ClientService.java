package sa.datamine.invoice.service;

import java.util.List;

import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Country;
import sa.datamine.invoice.repository.ClientRepository;
import sa.datamine.invoice.repository.CountryRepository;

@Service
@RequiredArgsConstructor
public class ClientService {

    private final ClientRepository clientRepository;
    private final CountryRepository countryRepository;

    public List<Client> findAll() {
        return clientRepository.findAll();
    }

    public Client findById(Integer id) {
        return clientRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Client not found"));
    }

    public Client save(Client client) {
        return clientRepository.save(client);
    }

    public void delete(Integer id) {
        clientRepository.deleteById(id);
    }

    public List<Country> getCountries() {
        return countryRepository.findAll();
    }
}