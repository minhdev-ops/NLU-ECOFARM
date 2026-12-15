package jakarta.ecofarm_backend.modules.batch.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Builder
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class BatchListItemResponse {

    private Long id;
    private String batchCode;
    private String status;
    private Boolean locked;
    private Long greenhouseId;
    private String greenhouseName;
    private Long varietyId;
    private String varietyName;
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
    private Long version;
    private Long createdAt;
    private Long updatedAt;
}
