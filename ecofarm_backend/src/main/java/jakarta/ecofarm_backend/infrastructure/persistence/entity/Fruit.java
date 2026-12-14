package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(
        name = "fruits",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_fruits_qr_code_serial",
                columnNames = {"qr_code_id", "serial_no"}
        )
)
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class Fruit extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "qr_code_id", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private QrCode qrCode;

    @Column(name = "serial_no", nullable = false)
    private Integer serialNo;

    @Override
    public String toString() {
        return "Fruit{id=" + getId() + ", serialNo=" + serialNo + "}";
    }
}
