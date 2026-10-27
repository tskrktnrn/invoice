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
@Table(name = "spreadsheet_attachments")
@Getter
@Setter
@NoArgsConstructor
public class SpreadsheetAttachments {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_spreadsheet_attachments")
    private Integer idSpreadsheetAttachments;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "spreadsheet_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_spreadsheet_attachments_spreadsheet"))
    private Spreadsheet spreadsheet;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "path", nullable = false, length = 500)
    private String path;

    @CreationTimestamp
    @Column(name = "date_add", nullable = false, updatable = false)
    private LocalDateTime dateAdd;
}