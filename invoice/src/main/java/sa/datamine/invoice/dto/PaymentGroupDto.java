package sa.datamine.invoice.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.AllArgsConstructor;
import lombok.Getter;
import sa.datamine.invoice.entity.Client;
import sa.datamine.invoice.entity.Country;
import sa.datamine.invoice.entity.Currency;
import sa.datamine.invoice.entity.Payment;

/**
 * A payment alone, or the payments linked together (same id_link): a row of the payment list, and the "mother"
 * of a payment view (first date, clients, totals). Linked payments have one client, or clients linked together.
 */
@Getter
@AllArgsConstructor
public class PaymentGroupDto {

    /** Link id shared by the payments; null for a payment alone (or for a group not created yet). */
    private final Integer idLink;

    /** By payment date, then id. */
    private final List<Payment> payments;

    public boolean isLinked() {
        return payments.size() > 1;
    }

    /** The payment that carries the GP invoice links of the group: the oldest one (smallest id). */
    public Payment getCarrier() {
        return payments.stream().min(Comparator.comparing(Payment::getIdPayment)).orElseThrow();
    }

    /** Date of the first payment. */
    public LocalDateTime getDatePayment() {
        return payments.get(0).getDatePayment();
    }

    /** The first client of the payments, null when none has one: the client given to the payments without. */
    public Client getClient() {
        return payments.stream().map(Payment::getClient).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** The clients of the payments, each once, in the order of the payments. */
    public List<Client> getClients() {
        return List.copyOf(payments.stream().map(Payment::getClient).filter(Objects::nonNull)
                .collect(Collectors.toMap(Client::getIdClient, client -> client, (first, same) -> first,
                        LinkedHashMap::new)).values());
    }

    /** True when the payments have one client at most, or clients linked together (same id_link). */
    public boolean isClientsCompatible() {
        List<Client> clients = getClients();
        Integer idLink = clients.isEmpty() ? null : clients.get(0).getIdLink();
        return clients.size() < 2 || (idLink != null && clients.stream().allMatch(c -> idLink.equals(c.getIdLink())));
    }

    /** Names of the clients, each once: "Acme, Beta"; null when no payment has a client. */
    public String getClientNames() {
        return join(getClients().stream().map(Client::getName));
    }

    /** CIDs of the clients that have one, each once; null when none. */
    public String getCids() {
        return join(getClients().stream().map(Client::getCid).filter(Objects::nonNull));
    }

    /** Countries of the clients that have one, each once; null when none. */
    public String getCountryNames() {
        return join(getClients().stream().map(Client::getCountry).filter(Objects::nonNull).map(Country::getName)
                .distinct());
    }

    private static String join(Stream<String> texts) {
        String joined = texts.collect(Collectors.joining(", "));
        return joined.isEmpty() ? null : joined;
    }

    public BigDecimal getReceivedTotal() {
        return total(Payment::getReceivedAmount);
    }

    public String getReceivedCurrency() {
        return currency(Payment::getReceivedCurrency);
    }

    /** Sum of the invoice amounts given; null when no payment has one. */
    public BigDecimal getInvoiceTotal() {
        return total(Payment::getInvoiceAmount);
    }

    public String getInvoiceCurrency() {
        return currency(Payment::getInvoiceCurrency);
    }

    /** Sum of the WHT given (in the invoice currency); null when no payment has one. */
    public BigDecimal getWhtTotal() {
        return total(Payment::getWhtAmount);
    }

    /** Names of the payments, for the messages: "ACC-1001 · 2026-11-03, ...". */
    public String getLabels() {
        return String.join(", ", payments.stream().map(Payment::getLabel).toList());
    }

    private BigDecimal total(Function<Payment, BigDecimal> amount) {
        return payments.stream().map(amount).filter(Objects::nonNull).reduce(BigDecimal::add).orElse(null);
    }

    /** Code of the currency when every amount given uses the same one; "Mixed" otherwise. */
    private String currency(Function<Payment, Currency> currency) {
        List<String> codes = payments.stream().map(currency).filter(Objects::nonNull).map(Currency::getCode).distinct().toList();
        return codes.size() == 1 ? codes.get(0) : codes.isEmpty() ? null : "Mixed";
    }
}
