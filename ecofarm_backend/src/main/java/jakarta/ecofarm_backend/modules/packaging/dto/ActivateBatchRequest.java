package jakarta.ecofarm_backend.modules.packaging.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ActivateBatchRequest {
    @Min(value = 1, message = "unitCount must be at least 1 (number of fruits)")
    @Max(value = 100000, message = "unitCount must be at most 100000 (number of fruits)")
    private Integer unitCount;

    @DecimalMin(value = "0.001", message = "weightKg must be positive")
    private BigDecimal weightKg;

    @Size(max = 1000, message = "notes must be at most 1000 characters")
    private String notes;

    private Long version;

    private Boolean publishPublic;

    public ActivateBatchRequest(Integer unitCount, BigDecimal weightKg, String notes, Long version) {
        this.unitCount = unitCount;
        this.weightKg = weightKg;
        this.notes = notes;
        this.version = version;
    }
}
