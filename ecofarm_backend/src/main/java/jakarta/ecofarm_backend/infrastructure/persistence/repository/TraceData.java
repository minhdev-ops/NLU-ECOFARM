package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TraceData {

    private String qrCode;
    private String qrStatus;
    private Long generatedAt;
    private Long activatedAt;
    private String packageCode;
    private BigDecimal weightKg;
    private Integer unitCount;

    private Long batchId;
    private String batchCode;
    private String batchStatus;
    private Long startDate;
    private Long expectedHarvestDate;
    private Long actualHarvestDate;
    private Integer quantityPlanted;

    private Long greenhouseId;
    private String greenhouseName;
    private String greenhouseLocation;

    private String varietyName;
    private String varietyDescription;
    private Integer growthCycleDays;

    private List<CertificateData> certificates;
    private List<TraceEventData> timeline;
    private List<CultivationEvent> events;
    private QcMetricData metrics;

    private String rootHash;
    private Integer eventCount;
    private Long snapshotId;
    private String snapshotMetadata;

    private List<AnchorData> anchors;
    private List<RecallData> recalls;
    private Boolean batchActive;
    private Boolean recalled;
}
