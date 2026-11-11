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
@Table(name = "payment_details")
@Getter
@Setter
@NoArgsConstructor
public class PaymentDetails {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_payment_details")
    private Integer idPaymentDetails;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_payment_details_payment"))
    private Payment payment;

    /** The GP invoice: its reference, amount and currency are on gp_invoice. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gp_invoice_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_payment_details_gp_invoice"))
    private GpInvoice gpInvoice;

    @CreationTimestamp
    @Column(name = "date_add", nullable = false, updatable = false)
    private LocalDateTime dateAdd;

    // Read from the GP invoice (not columns of payment_details): the matching and the screens use them.

    public String getGpId() {
        return gpInvoice == null ? null : gpInvoice.getReference();
    }

    public BigDecimal getAmount() {
        return gpInvoice == null ? null : gpInvoice.getAmount();
    }

    public Currency getCurrency() {
        return gpInvoice == null ? null : gpInvoice.getCurrency();
    }
}