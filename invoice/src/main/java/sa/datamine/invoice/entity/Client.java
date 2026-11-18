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
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "client")
@Getter
@Setter
public class Client {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_client")
    private Integer idClient;

    /** What the bank gives: client or company name, bank account number... */
    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "billing_address", length = 500)
    private String billingAddress;

    /** Client ID in the internal system (CID001...): optional, entered later; unique when given. */
    @Column(name = "cid", length = 100)
    private String cid;

    /** Null when not given (a client imported without a country, or with one that is not in the list). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "country_id", foreignKey = @ForeignKey(name = "FK_client_country"))
    private Country country;

    /** Shared by the clients linked together (dbo.seq_client_id_link); null for a client alone. */
    @Column(name = "id_link")
    private Integer idLink;
}