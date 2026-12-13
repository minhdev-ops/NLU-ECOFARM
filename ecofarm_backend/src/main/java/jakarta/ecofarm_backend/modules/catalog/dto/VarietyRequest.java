package jakarta.ecofarm_backend.modules.catalog.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.math.BigDecimal;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@ToString
@JsonIgnoreProperties(ignoreUnknown = true)
public class VarietyRequest {
    @NotBlank(message = "Variety code must not be blank")
    @Size(max = 32, message = "Variety code must be at most 32 characters")
    private String code;

    @NotBlank(message = "Variety name must not be blank")
    @Size(max = 255, message = "Variety name must be at most 255 characters")
    private String name;

    private String description;

    @Min(value = 1, message = "Số ngày thu hoạch dự kiến phải lớn hơn 0")
    @Max(value = 365, message = "Số ngày thu hoạch dự kiến tối đa 365 ngày")
    private Integer daysPollinationToHarvest;

    @Min(value = 1, message = "Chu kỳ sinh trưởng phải lớn hơn 0")
    @Max(value = 365, message = "Chu kỳ sinh trưởng tối đa 365 ngày")
    private Integer growthCycleDays;

    @DecimalMin(value = "0.0", message = "Độ Brix tối thiểu phải lớn hơn hoặc bằng 0")
    @DecimalMax(value = "30.0", message = "Độ Brix tối đa 30.0")
    private BigDecimal minBrix;

    @Min(value = 0, message = "Số ngày cách ly phải lớn hơn hoặc bằng 0")
    @Max(value = 180, message = "Số ngày cách ly tối đa 180 ngày")
    private Integer minIsolationDays;

    private Boolean active;

    @PositiveOrZero
    private Long version;
}
