package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import jakarta.ecofarm_backend.common.enums.QcRecordStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QcMetricData {
    private QcRecordStatus status;
    private Integer sampleSize;
    private Integer passCount;
    private Integer failCount;
    private String testResults;
    private Long inspectedAt;
}
