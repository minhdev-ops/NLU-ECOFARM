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
    private Integer daysPollinationToHarvest;
    private Integer growthCycleDays;
    private BigDecimal minBrix;
    private Integer minIsolationDays;
    private Long batchCount;
    private Boolean active;
    private Long version;
    private Long createdAt;
    private Long updatedAt;
}
