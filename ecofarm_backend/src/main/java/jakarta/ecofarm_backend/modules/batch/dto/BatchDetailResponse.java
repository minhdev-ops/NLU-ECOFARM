package jakarta.ecofarm_backend.modules.batch.dto;

import jakarta.ecofarm_backend.common.dto.response.WorkerSummaryResponse;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Builder
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class BatchDetailResponse {

    private Long id;
    private String batchCode;
    private String status;
    private Boolean locked;
    private Long greenhouseId;
    private String greenhouseName;
    private Long varietyId;
    private String varietyName;
    private Integer growthCycleDays;
    private BigDecimal minBrix;
    private BigDecimal maxBrix;
    private BigDecimal minWeight;
    private BigDecimal maxWeight;
    private Integer minIsolationDays;
    private BigDecimal toleranceMinBrix;
    private BigDecimal toleranceMaxBrix;
    private BigDecimal toleranceMinWeight;
    private BigDecimal toleranceMaxWeight;
    private Long startDate;
    private Long expectedHarvestDate;
    private Long actualHarvestDate;
    private Integer quantityPlanted;
    private String notes;
    private Long pollinationDate;
    private Long createdBy;
    private String createdByName;
    private Long assignedEngineerId;
    private String assignedEngineerName;
    private String assignedEngineerEmail;
    private Boolean assignedEngineerActive;
    private Long workerCount;
    private Long eventCount;
    private List<WorkerSummaryResponse> assignedUsers;
    private List<String> allowedNextEvents;
    private Long version;
    private Long createdAt;
    private Long updatedAt;
}
