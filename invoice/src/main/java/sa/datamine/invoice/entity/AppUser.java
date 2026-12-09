package sa.datamine.invoice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

/**
 * Table app_user ("user" is a reserved word in SQL Server). The class is named AppUser to avoid
 * clashes with other User / Principal types (java.security.Principal, Spring Security User...).
 */
@Entity
@Table(name = "app_user",
        uniqueConstraints = @UniqueConstraint(name = "UQ_user_email", columnNames = "email"))
@Getter
@Setter
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_user")
    private Integer idUser;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    /**
     * Object id of the person in Microsoft Entra ID ("oid" claim): the link used at each sign-in, so a change of name
     * or email in Entra ID keeps the same account. NULL until the first sign-in of an account created before Entra ID.
     */
    @Column(name = "entra_object_id", length = 36)
    private String entraObjectId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_user_role"))
    private Role role;

    /** Only an ACTIVE user can log in. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_status_id", nullable = false,
            foreignKey = @ForeignKey(name = "FK_user_status"))
    private UserStatus userStatus;

    @CreationTimestamp
    @Column(name = "date_add", nullable = false, updatable = false)
    private LocalDateTime dateAdd;
}