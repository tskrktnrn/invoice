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
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

/** One row per status given to a GP invoice: who gave it, the status, a note and the date. */
@Entity
@Table(name = "gp_invoice_status_history")
@Getter
@Setter
@NoArgsConstructor
public class GpInvoiceStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_gp_invoice_status_history")
    private Integer idGpInvoiceStatusHistory;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gp_invoice_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_gp_invoice_status_history_gp_invoice"))
    private GpInvoice gpInvoice;

    /** The status the GP invoice received. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gp_invoice_status_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_gp_invoice_status_history_status"))
    private GpInvoiceStatus status;

    /** Who made the change; null when a migration did. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "changed_by_id",
            foreignKey = @ForeignKey(name = "FK_gp_invoice_status_history_changed_by"))
    private AppUser changedBy;

    @Column(name = "note", columnDefinition = "NVARCHAR(MAX)")
    private String note;

    @CreationTimestamp
    @Column(name = "date_add", nullable = false, updatable = false)
    private LocalDateTime dateAdd;
}
