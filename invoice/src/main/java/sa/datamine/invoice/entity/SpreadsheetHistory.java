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

@Entity
@Table(name = "spreadsheet_history")
@Getter
@Setter
@NoArgsConstructor
public class SpreadsheetHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_spreadsheet_history")
    private Integer idSpreadsheetHistory;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "spreadsheet_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_spreadsheet_history_spreadsheet"))
    private Spreadsheet spreadsheet;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "spreadsheet_status_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_spreadsheet_history_status"))
    private SpreadsheetStatus spreadsheetStatus;

    /** Nullable : toutes les entrées d'historique ne sont pas liées à un détail. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "spreadsheet_details_id",
            foreignKey = @ForeignKey(name = "FK_spreadsheet_history_details"))
    private SpreadsheetDetails spreadsheetDetails;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_spreadsheet_history_user"))
    private AppUser user;

    @Column(name = "note", columnDefinition = "NVARCHAR(MAX)")
    private String note;

    @CreationTimestamp
    @Column(name = "date_add", nullable = false, updatable = false)
    private LocalDateTime dateAdd;
}