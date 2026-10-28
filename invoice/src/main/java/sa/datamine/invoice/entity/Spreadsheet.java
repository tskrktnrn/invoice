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
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "spreadsheet")
@Getter
@Setter
@NoArgsConstructor
public class Spreadsheet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_spreadsheet")
    private Integer idSpreadsheet;

        @CreationTimestamp
        @Column(name = "date_add", nullable = false, updatable = false)
        private LocalDateTime dateAdd;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "client_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_spreadsheet_client"))
    private Client client;

    @Column(name = "description", length = 500)
    private String description;

    /** Identifiant de facture : simple colonne, pas une clé étrangère. */
    @Column(name = "invoice_id", nullable = false, length = 50)
    private String invoiceId;

    @Column(name = "invoice_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal invoiceAmount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_currency_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_spreadsheet_invoice_currency"))
    private Currency invoiceCurrency;

    /** Renseigné avec receivedCurrency, ou tous deux null (CK_spreadsheet_received_pair). */
    @Column(name = "received_amount", precision = 18, scale = 2)
    private BigDecimal receivedAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "received_currency_id",
            foreignKey = @ForeignKey(name = "FK_spreadsheet_received_currency"))
    private Currency receivedCurrency;
}