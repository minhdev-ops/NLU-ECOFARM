package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.ecofarm_backend.common.enums.QrCodeEvent;
import jakarta.ecofarm_backend.common.enums.QrCodeStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "qr_codes", uniqueConstraints = @UniqueConstraint(name = "uk_qr_codes_qr_code", columnNames = "qr_code"))
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class QrCode extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "package_id", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private PackageEntity pkg;

    @Column(name = "qr_code", nullable = false, unique = true, length = 255)
    private String qrCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 50)
    @Setter(AccessLevel.NONE)
    private QrCodeStatus status;

    @Column(name = "generated_at")
    private Long generatedAt;

    @Column(name = "activated_at")
    private Long activatedAt;

    @OneToMany(mappedBy = "qrCode", fetch = FetchType.LAZY)
    @Builder.Default
    private List<QrScanLog> scanLogs = new ArrayList<>();

    @OneToMany(mappedBy = "qrCode", fetch = FetchType.LAZY)
    @Builder.Default
    private List<Fruit> fruits = new ArrayList<>();

    public QrCodeStatus fire(QrCodeEvent event) {
        if (status == null) {
            throw new IllegalStateException("Cannot fire event " + event + " on null status");
        }
        QrCodeStatus target = status.fire(event);
        this.status = target;
        return target;
    }

    public boolean canFire(QrCodeEvent event) {
        return status != null && status.canFire(event);
    }

    public void applyStatus(QrCodeStatus next) {
        this.status = next;
    }

    @Override
    public String toString() {
        return "QrCode{id=" + getId() + ", qrCode='" + qrCode + "', status=" + status + "}";
    }
}
