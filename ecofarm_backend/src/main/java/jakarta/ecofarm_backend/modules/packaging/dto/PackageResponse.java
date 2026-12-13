package jakarta.ecofarm_backend.modules.packaging.dto;

import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PackageResponse {
    @Positive
    private Long id;
    @Positive
    private Long batchId;
    private String packageCode;
    private BigDecimal weightKg;
    private Integer unitCount;
    private String notes;
    @Positive
    private Long packedBy;
    @Positive
    private Long packedAt;
}
