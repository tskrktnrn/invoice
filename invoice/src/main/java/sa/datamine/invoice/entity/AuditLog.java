package sa.datamine.invoice.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "audit_log")
@Getter
@Setter
@NoArgsConstructor
public class AuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_audit_log")
    private Long id;
    @Column(name = "user_id")
    private Integer userId;
    @Column(name = "username", length = 255)
    private String username;
    @Column(name = "action", nullable = false, length = 40)
    private String action;
    @Column(name = "entity_name", length = 100)
    private String entityName;
    @Column(name = "entity_id", length = 100)
    private String entityId;
    @Column(name = "description", nullable = false, length = 1000)
    private String description;
    @Lob
    @Column(name = "old_values")
    private String oldValues;
    @Lob
    @Column(name = "new_values")
    private String newValues;
    @Column(name = "ip_address", length = 100)
    private String ipAddress;
    @Column(name = "user_agent", length = 1000)
    private String userAgent;
    @Column(name = "event_timestamp", nullable = false)
    private LocalDateTime timestamp;
    @Column(name = "status", nullable = false, length = 20)
    private String status;
    @Lob
    @Column(name = "additional_data")
    private String additionalData;
}
