package sa.datamine.invoice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Status of a GP invoice: every new GP invoice is PENDING VALIDATION, an administrator validates it. */
@Entity
@Table(name = "gp_invoice_status",
        uniqueConstraints = @UniqueConstraint(name = "UQ_gp_invoice_status_code", columnNames = "code"))
@Getter
@Setter
@NoArgsConstructor
public class GpInvoiceStatus {

    /** Codes stored in the code column: the application relies on them. */
    public static final String PENDING_VALIDATION = "PENDING VALIDATION";
    public static final String VALIDATED = "VALIDATED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_gp_invoice_status")
    private Integer idGpInvoiceStatus;

    @Column(name = "code", nullable = false, length = 30)
    private String code;

    @Column(name = "value", nullable = false, length = 100)
    private String value;
}
