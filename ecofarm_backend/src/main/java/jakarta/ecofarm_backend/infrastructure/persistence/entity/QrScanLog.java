package jakarta.ecofarm_backend.infrastructure.persistence.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "qr_scan_logs")
@Getter
@Setter
@SuperBuilder
@AllArgsConstructor
@NoArgsConstructor
public class QrScanLog extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "qr_code_id", nullable = false, foreignKey = @ForeignKey(ConstraintMode.NO_CONSTRAINT))
    @JsonIgnore
    private QrCode qrCode;

    @Column(name = "scanned_at")
    private Long scannedAt;

    @Column(name = "scanner_ip", length = 50)
    private String scannerIp;

    @Column(name = "scanner_location", length = 255)
    private String scannerLocation;

    @Column(name = "user_agent", columnDefinition = "TEXT")
    private String userAgent;

    @Override
    public String toString() {
        return "QrScanLog{id=" + getId() + ", scannedAt=" + scannedAt + "}";
    }
}
