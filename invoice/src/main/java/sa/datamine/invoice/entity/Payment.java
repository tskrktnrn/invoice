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
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "payment")
@Getter
@Setter
@NoArgsConstructor
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_payment")
    private Integer idPayment;

        @Column(name = "date_add", nullable = false)
        private LocalDateTime dateAdd;

    /** Null for an imported payment until a client is selected. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id",
            foreignKey = @ForeignKey(name = "FK_payment_client"))
    private Client client;

    @Column(name = "description", length = 500)
    private String description;

    /** Invoice identifier: a plain column, not a foreign key. */
    @Column(name = "invoice_id", nullable = false, length = 50)
    private String invoiceId;

    @Column(name = "invoice_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal invoiceAmount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_currency_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_payment_invoice_currency"))
    private Currency invoiceCurrency;

    /** Set together with receivedCurrency, or both null (CK_payment_received_pair). */
    @Column(name = "received_amount", precision = 18, scale = 2)
    private BigDecimal receivedAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "received_currency_id",
            foreignKey = @ForeignKey(name = "FK_payment_received_currency"))
    private Currency receivedCurrency;
}