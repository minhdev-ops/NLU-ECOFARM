package jakarta.ecofarm_backend.modules.catalog.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.ecofarm_backend.common.constant.ValidationConstants;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.math.BigDecimal;

@Builder
@AllArgsConstructor
@NoArgsConstructor
@Getter
@ToString
@JsonIgnoreProperties(ignoreUnknown = true)
public class VarietyRequest {

    @NotBlank(message = "Variety code is required")
    @Size(
            max = ValidationConstants.CATALOG_CODE_MAX_LENGTH,
            message = "Variety code must be at most 32 characters")
    private String code;

    @NotBlank(message = "Variety name is required")
    @Size(
            max = ValidationConstants.CATALOG_NAME_MAX_LENGTH,
            message = "Variety name must be at most 128 characters")
    private String name;

    private String description;

    @Min(value = 1, message = "Growth cycle days must be at least 1")
    @Max(value = 365, message = "Growth cycle days must be at most 365")
    private Integer growthCycleDays;

    @NotNull(message = "Minimum Brix is required")
    @DecimalMin(
            value = ValidationConstants.QC_MIN_BRIX,
            message = "Minimum Brix must be between 0.0 and 30.0")
    @DecimalMax(
            value = ValidationConstants.QC_MAX_BRIX,
            message = "Minimum Brix must be between 0.0 and 30.0")
    private BigDecimal minBrix;

    @NotNull(message = "Maximum Brix is required")
    @DecimalMin(
            value = ValidationConstants.QC_MIN_BRIX,
            message = "Maximum Brix must be between 0.0 and 30.0")
    @DecimalMax(
            value = ValidationConstants.QC_MAX_BRIX,
            message = "Maximum Brix must be between 0.0 and 30.0")
    private BigDecimal maxBrix;

    @NotNull(message = "Minimum weight is required")
    @DecimalMin(
            value = ValidationConstants.QC_MIN_WEIGHT,
            message = "Minimum weight must be between 0.1 and 10.0 kg")
    @DecimalMax(
            value = ValidationConstants.QC_MAX_WEIGHT,
            message = "Minimum weight must be between 0.1 and 10.0 kg")
    private BigDecimal minWeight;

    @NotNull(message = "Maximum weight is required")
    @DecimalMin(
            value = ValidationConstants.QC_MIN_WEIGHT,
            message = "Maximum weight must be between 0.1 and 10.0 kg")
    @DecimalMax(
            value = ValidationConstants.QC_MAX_WEIGHT,
            message = "Maximum weight must be between 0.1 and 10.0 kg")
    private BigDecimal maxWeight;

    @Min(
            value = ValidationConstants.MIN_ISOLATION_DAYS,
            message = "Minimum isolation days must be greater than or equal to 0")
    @Max(value = 180, message = "Minimum isolation days must be at most 180")
    private Integer minIsolationDays;

    @DecimalMin(
            value = ValidationConstants.QC_MIN_BRIX,
            message = "Tolerance minimum Brix must be between 0.0 and 30.0")
    @DecimalMax(
            value = ValidationConstants.QC_MAX_BRIX,
            message = "Tolerance minimum Brix must be between 0.0 and 30.0")
    private BigDecimal toleranceMinBrix;

    @DecimalMin(
            value = ValidationConstants.QC_MIN_BRIX,
            message = "Tolerance maximum Brix must be between 0.0 and 30.0")
    @DecimalMax(
            value = ValidationConstants.QC_MAX_BRIX,
            message = "Tolerance maximum Brix must be between 0.0 and 30.0")
    private BigDecimal toleranceMaxBrix;

    @DecimalMin(
            value = ValidationConstants.QC_MIN_WEIGHT,
            message = "Tolerance minimum weight must be between 0.1 and 10.0 kg")
    @DecimalMax(
            value = ValidationConstants.QC_MAX_WEIGHT,
            message = "Tolerance minimum weight must be between 0.1 and 10.0 kg")
    private BigDecimal toleranceMinWeight;

    @DecimalMin(
            value = ValidationConstants.QC_MIN_WEIGHT,
            message = "Tolerance maximum weight must be between 0.1 and 10.0 kg")
    @DecimalMax(
            value = ValidationConstants.QC_MAX_WEIGHT,
            message = "Tolerance maximum weight must be between 0.1 and 10.0 kg")
    private BigDecimal toleranceMaxWeight;

    private Boolean active;

    @PositiveOrZero
    private Long version;
}
