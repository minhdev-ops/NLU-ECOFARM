package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "certificates")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Certificate extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "greenhouse_id", foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private Greenhouse greenhouse;

    @Column(name = "certificate_type", length = 100)
    private String certificateType;

    @Column(name = "issuer", length = 255)
    private String issuer;

    @Column(name = "issue_date")
    private Long issueDate;

    @Column(name = "expiry_date")
    private Long expiryDate;

    @Column(name = "certificate_url", length = 1000)
    private String certificateUrl;

    @Override
    public String toString() {
        return "Certificate{id=" + getId() + ", certificateType='" + certificateType + "', issuer='" + issuer + "'}";
    }
}
