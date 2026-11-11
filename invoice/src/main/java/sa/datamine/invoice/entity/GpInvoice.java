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
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

/** Invoice of the internal system (GP). Linked to a payment through payment_details. */
@Entity
@Table(name = "gp_invoice",
        uniqueConstraints = @UniqueConstraint(name = "UQ_gp_invoice_reference", columnNames = "reference"))
@Getter
@Setter
public class GpInvoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_gp_invoice")
    private Integer idGpInvoice;

    /** GP invoice identifier, unique whatever its case. */
    @Column(name = "reference", nullable = false, length = 50)
    private String reference;

    @Column(name = "amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "currency_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_gp_invoice_currency"))
    private Currency currency;

    @CreationTimestamp
    @Column(name = "date_add", nullable = false, updatable = false)
    private LocalDateTime dateAdd;

    /** Date of the invoice in GP; optional. */
    @Column(name = "date_invoice")
    private LocalDate dateInvoice;

    /** Current status; every change is written to gp_invoice_status_history. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gp_invoice_status_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_gp_invoice_status"))
    private GpInvoiceStatus status;

    /** How a GP invoice is shown in a list: "S005 - 1,000.00 USD". */
    public String getLabel() {
        return reference + " - " + String.format(Locale.US, "%,.2f", amount) + " " + currency.getCode();
    }

    public boolean isValidated() {
        return status != null && GpInvoiceStatus.VALIDATED.equals(status.getCode());
    }
}
