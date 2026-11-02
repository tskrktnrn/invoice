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
@Table(name = "spreadsheet_details")
@Getter
@Setter
@NoArgsConstructor
public class SpreadsheetDetails {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_spreadsheet_details")
    private Integer idSpreadsheetDetails;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "spreadsheet_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_spreadsheet_details_spreadsheet"))
    private Spreadsheet spreadsheet;

    @Column(name = "amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "currency_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_spreadsheet_details_currency"))
    private Currency currency;

    @CreationTimestamp
    @Column(name = "date_add", nullable = false, updatable = false)
    private LocalDateTime dateAdd;

    /** GP invoice identifier: a plain column, not a foreign key. */
    @Column(name = "gp_id", length = 50)
    private String gpId;
}