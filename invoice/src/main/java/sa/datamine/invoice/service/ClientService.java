package sa.datamine.invoice.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.ClientGroupDto;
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
     * One page of the rows of the client list: the clients whose name contains the first text OR whose CID contains
     * the second one (a blank text is ignored; both blank = all clients), in the given country (null = any). A row is
     * a client alone, or the clients linked together: shown when one of them matches, with all of them. The net
     * amount bounds (null = none) keep the clients whose net amount in one of their currencies is within them.
     */
    public Page<ClientGroupDto> findPage(String name, String cid, Integer countryId, BigDecimal minNet,
                                         BigDecimal maxNet, int page) {
        String namePattern = PageSupport.containsPattern(name);
        String cidPattern = PageSupport.containsPattern(cid);
        Page<Integer> keys = PageSupport.query(page, LIST_PAGE_SIZE,
                pageable -> clientRepository.searchRowKeys(namePattern, cidPattern, countryId, minNet, maxNet,
                        pageable));
        Map<Integer, List<Client>> rows = keys.isEmpty() ? Map.of()
                : clientRepository.findByRowKeys(keys.getContent()).stream().collect(Collectors.groupingBy(
                        client -> client.getIdLink() == null ? client.getIdClient() : -client.getIdLink()));
        return keys.map(key -> new ClientGroupDto(key < 0 ? -key : null, rows.get(key)));
    }

    /** The other clients linked with this one (none for a client alone, or not saved yet). */
    public List<Client> findLinkedWith(Integer id) {
        Integer idLink = id == null ? null : findById(id).getIdLink();
        return idLink == null ? List.of() : clientRepository.findByIdLinkOrderByNameAscIdClientAsc(idLink).stream()
                .filter(other -> !other.getIdClient().equals(id)).toList();
    }

    public Client findById(Integer id) {
        return clientRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Client"));
    }

    /**
     * The name is required, the country is optional; the texts fit their columns; a CID belongs to one client. The
     * form does not carry the link: a client keeps the link it has, and a new client has none (a link sent with the
     * form is ignored: clients are linked only through ClientLinkService).
     */
    public Client save(Client client) {
        if (client.getName() == null || client.getName().isBlank()) {
            throw new BusinessException("Client is required.");
        }
        PaymentService.checkLength(client.getName(), 150, "Client");
        PaymentService.checkLength(client.getCid(), 100, "CID");
        PaymentService.checkLength(client.getBillingAddress(), 500, "Billing address");
        if (client.getCid() != null) {
            clientRepository.findFirstByCidIgnoreCase(client.getCid())
                    .filter(other -> !other.getIdClient().equals(client.getIdClient()))
                    .ifPresent(other -> {
                        throw new FieldException("cid", "CID " + client.getCid()
                                + " cannot be used: client " + other.getName() + " already has it."
                                + " Use another CID or edit that client.");
                    });
        }
        client.setIdLink(client.getIdClient() == null ? null : findById(client.getIdClient()).getIdLink());
        return clientRepository.save(client);
    }

    /**
     * Flushed here so that a client still used by payments fails now (DataIntegrityViolationException). A group of
     * two clients is dissolved: the client left alone is no longer linked.
     */
    @Transactional
    public void delete(Integer id) {
        Integer idLink = findById(id).getIdLink();
        if (idLink != null) {
            List<Client> group = clientRepository.findByIdLinkOrderByNameAscIdClientAsc(idLink);
            if (group.size() == 2) {
                group.forEach(member -> member.setIdLink(null));
            }
        }
        clientRepository.deleteById(id);
        clientRepository.flush();
    }

    public List<Country> getCountries() {
        return countryRepository.findAllByOrderByNameAsc();
    }
}