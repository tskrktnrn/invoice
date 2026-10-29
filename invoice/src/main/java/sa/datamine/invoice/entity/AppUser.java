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
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

/**
 * Table SQL "user"(mot réservé SQL Server) : le nom est quoté, Hibernate
 * génère [user]. La classe s'appelle AppUser pour éviter les conflits
 *(va.security.Principal, Spring Security User, etc.).
 */
@Entity
@Table(name = "app_user",
        uniqueConstraints = @UniqueConstraint(name = "UQ_user_email", columnNames = "email"))
@Getter
@Setter
@NoArgsConstructor
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_user")
    private Integer idUser;

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    /** Hash du mot de passe(Crypt, Argon2...), jamais en clair. */
    @Column(name = "password", nullable = false, length = 255)
    private String password;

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