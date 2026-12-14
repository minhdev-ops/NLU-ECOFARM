package jakarta.ecofarm_backend.modules.catalog.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Builder
@Getter
@AllArgsConstructor
@NoArgsConstructor
public class VarietyResponse {
    private Long id;
    private String code;
    private String name;
    private String description;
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
    private Long batchCount;
    private Boolean active;
    private Long version;
    private Long createdAt;
    private Long updatedAt;
}
