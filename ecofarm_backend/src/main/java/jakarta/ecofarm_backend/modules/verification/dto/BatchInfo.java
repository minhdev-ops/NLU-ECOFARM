package jakarta.ecofarm_backend.modules.verification.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BatchInfo {
    String batchCode;
    String status;
    String varietyName;
    String greenhouseName;
    String greenhouseLocation;
    Long startDate;
    Long expectedHarvestDate;
    Long actualHarvestDate;
    Integer quantityPlanted;
    Boolean active;
    Boolean recalled;
}
