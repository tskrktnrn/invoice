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

/** Status of a user account. Only an ACTIVE user can log in. */
@Entity
@Table(name = "user_status",
        uniqueConstraints = @UniqueConstraint(name = "UQ_user_status_code", columnNames = "code"))
@Getter
@Setter
@NoArgsConstructor
public class UserStatus {

    /** Codes stored in the code column: the application relies on them. */
    public static final String ACTIVE = "ACTIVE";
    public static final String INACTIVE = "INACTIVE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_user_status")
    private Integer idUserStatus;

    @Column(name = "code", nullable = false, length = 30)
    private String code;

    @Column(name = "value", nullable = false, length = 100)
    private String value;
}
