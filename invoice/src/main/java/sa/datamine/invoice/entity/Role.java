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

@Entity
@Table (name = "role",
        uniqueConstraints = @UniqueConstraint(name = "UQ_role_code", columnNames = "code"))
@Getter
@Setter 
@NoArgsConstructor
public class Role {
    public static final String ADMINISTRATOR = "ADMINISTRATOR";
    public static final String MEMBER = "MEMBER";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_role")
    private Integer idRole;

    @Column(name = "code", nullable = false, length = 30)
    private String code;

    @Column(name = "value", nullable = false, length = 100)
    private String value;

    /** The higher the number, the more privileges. */
    @Column(name = "role_level", nullable = false)
    private Integer role_level;
}