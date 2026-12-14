package jakarta.ecofarm_backend.modules.batch.dto;

import jakarta.ecofarm_backend.common.enums.QcRecordStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class QcResponse {
    private Long id;
    private Long eventId;
    private Long batchId;
    private String batchCode;
    private QcRecordStatus status;
    private Integer sampleSize;
    private Integer passCount;
    private Integer failCount;
    private Double avgBrix;
    private Double avgWeightKg;
    private BigDecimal minBrix;
    private BigDecimal maxBrix;
    private BigDecimal minWeight;
    private BigDecimal maxWeight;
    private Integer minIsolationDays;
    private BigDecimal toleranceMinBrix;
    private BigDecimal toleranceMaxBrix;
    private BigDecimal toleranceMinWeight;
    private BigDecimal toleranceMaxWeight;
    private Boolean passed;
    private Integer attemptNumber;
    private String failureReason;
    private Long quarantineDaysActual;
    private Integer quarantineDaysRequired;
    private Integer quarantineDaysDeficit;
    private List<Double> brixSamples;
    private List<Double> weightSamples;
    private List<String> photoHashes;
    private Long inspectedBy;
    private Long inspectedAt;
    private String actorRef;
    private String adminDecision;
    private String adminNote;
    private Long reviewedBy;
    private Long reviewedAt;
    private Boolean systemSuggestedPassed;
    private Long expectedHarvestDate;
    private Long daysSinceSowing;
    private Map<String, Object> criteriaEvaluation;
    private Map<String, Object> testResults;
    private String notes;
    private String message;
}
