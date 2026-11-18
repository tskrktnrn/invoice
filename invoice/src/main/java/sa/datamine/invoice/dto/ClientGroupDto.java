package sa.datamine.invoice.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;
import sa.datamine.invoice.entity.Client;

/** A client alone, or the clients linked together (same id_link): a row of the client list. */
@Getter
@AllArgsConstructor
public class ClientGroupDto {

    /** Link id shared by the clients; null for a client alone (or for a group not created yet). */
    private final Integer idLink;

    /** Alphabetical. */
    private final List<Client> clients;

    public boolean isLinked() {
        return clients.size() > 1;
    }

    /** Names of the clients, for the messages: "Acme, Beta". */
    public String getNames() {
        return String.join(", ", clients.stream().map(Client::getName).toList());
    }
}
