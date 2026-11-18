package sa.datamine.invoice.service;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.dto.ClientGroupDto;
import sa.datamine.invoice.dto.ClientLinkPlanDto;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.NotFoundException;
import sa.datamine.invoice.repository.ClientRepository;

/**
 * Links clients together (same id_link) and unlinks them. Only client.id_link is written: no foreign key changes,
 * a payment never changes client.
 * <ul>
 *   <li>Linking needs two rows at least (a client alone, or a group of linked clients). None linked yet: a new
 *       link id (dbo.seq_client_id_link). One group among them: the others join it. Several groups: they are merged
 *       under a new link id. Any client can be linked with any other.</li>
 *   <li>Unlinking one client of three or more: it leaves the group. In a group of two: the group is dissolved.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ClientLinkService {

    private static final Comparator<Client> BY_NAME =
            Comparator.comparing(Client::getName).thenComparing(Client::getIdClient);

    private final ClientRepository clientRepository;

    /** What linking the chosen clients will do; nothing is saved. */
    @Transactional(readOnly = true)
    public ClientLinkPlanDto plan(Collection<Integer> ids) {
        // A chosen client brings the clients already linked with it.
        Map<Integer, ClientGroupDto> existingGroups = new TreeMap<>();
        Map<Integer, Client> involved = new TreeMap<>();
        long rows = 0;
        for (Client client : clientRepository.findByIdClientIn(ids)) {
            if (client.getIdLink() == null) {
                involved.put(client.getIdClient(), client);
                rows++;
            } else if (!existingGroups.containsKey(client.getIdLink())) {
                List<Client> members = clientRepository.findByIdLinkOrderByNameAscIdClientAsc(client.getIdLink());
                existingGroups.put(client.getIdLink(), new ClientGroupDto(client.getIdLink(), members));
                members.forEach(member -> involved.put(member.getIdClient(), member));
                rows++;
            }
        }
        String error = rows < 2 ? "These clients cannot be linked: choose at least two clients "
                + "(a group of linked clients counts as one)." : null;
        return new ClientLinkPlanDto(new ClientGroupDto(null, involved.values().stream().sorted(BY_NAME).toList()),
                List.copyOf(existingGroups.values()), error);
    }

    /** Links the chosen clients (see the rules of the class) and returns the group they make. */
    public ClientGroupDto link(Collection<Integer> ids) {
        ClientLinkPlanDto plan = plan(ids);
        if (plan.getError() != null) {
            throw new BusinessException(plan.getError());
        }
        Integer idLink = plan.getExistingGroups().size() == 1
                ? plan.getExistingGroups().get(0).getIdLink()
                : clientRepository.nextLinkId();
        plan.getGroup().getClients().forEach(client -> client.setIdLink(idLink));
        return new ClientGroupDto(idLink, plan.getGroup().getClients());
    }

    /** Unlinks one client from the others; in a group of two, the group is dissolved. Returns the group it was in. */
    public ClientGroupDto unlink(Integer idClient) {
        Client client = clientRepository.findById(idClient)
                .orElseThrow(() -> new NotFoundException("Client"));
        if (client.getIdLink() == null) {
            throw new BusinessException("This client cannot be unlinked: it is not linked to other clients.");
        }
        List<Client> members = clientRepository.findByIdLinkOrderByNameAscIdClientAsc(client.getIdLink());
        ClientGroupDto group = new ClientGroupDto(client.getIdLink(), members);
        if (members.size() == 2) {
            members.forEach(member -> member.setIdLink(null));
        } else {
            client.setIdLink(null);
        }
        return group;
    }
}
