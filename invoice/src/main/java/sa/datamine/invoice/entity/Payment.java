package sa.datamine.invoice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "payment")
@Getter
@Setter
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_payment")
    private Integer idPayment;

    /** Date of the payment, entered by the user (or read from the bank file). */
    @Column(name = "date_payment", nullable = false)
    private LocalDateTime datePayment;

    /** Null for an imported payment until a client is selected. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id",
            foreignKey = @ForeignKey(name = "FK_payment_client"))
    private Client client;

    @Column(name = "description", nullable = false, length = 500)
    private String description;

    /** Set together with invoiceCurrency, or both null (CK_payment_invoice_pair). Any currency. */
    @Column(name = "invoice_amount", precision = 18, scale = 2)
    private BigDecimal invoiceAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invoice_currency_id",
            foreignKey = @ForeignKey(name = "FK_payment_invoice_currency"))
    private Currency invoiceCurrency;

    /** Amount received at the bank: always known. */
    @Column(name = "received_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal receivedAmount;

    /** USD or ZAR (the currencies of the two banks). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "received_currency_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_payment_received_currency"))
    private Currency receivedCurrency;

    /** Withholding tax: a free amount, in the invoice currency; optional. */
    @Column(name = "wht_amount", precision = 18, scale = 2)
    private BigDecimal whtAmount;

    /** Shared by the payments linked together (dbo.seq_id_link); null for a payment alone. */
    @Column(name = "id_link")
    private Integer idLink;

    /** How a payment is named on the screens and in the messages (it has no number): client and date. */
    public String getLabel() {
        String who = client == null ? "Not assigned" : client.getName();
        return who + " \u00b7 " + datePayment.toLocalDate();
    }

    /**
     * The journal entry found in the description, for display only (not a column): an unallocated import writes
     * "Reference - Journal Entry", or the journal entry alone. Its last part when it is a number; null otherwise
     * (a payment typed in the form or imported from a bank statement).
     */
    public String getJournalEntry() {
        if (description == null) {
            return null;
        }
        int separator = description.lastIndexOf(" - ");
        String last = (separator < 0 ? description : description.substring(separator + 3)).trim();
        return last.matches("\\d+") ? last : null;
    }

    /**
     * The description without its journal entry, for display only: "Reference - Journal Entry" gives "Reference";
     * the journal entry alone gives an empty text; any other description is returned as it is.
     */
    public String getDescriptionWithoutJournalEntry() {
        if (getJournalEntry() == null) {
            return description;
        }
        int separator = description.lastIndexOf(" - ");
        return separator < 0 ? "" : description.substring(0, separator).trim();
    }
}