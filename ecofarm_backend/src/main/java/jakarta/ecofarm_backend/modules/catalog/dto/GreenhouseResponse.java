package jakarta.ecofarm_backend.modules.catalog.dto;

import jakarta.ecofarm_backend.common.enums.GreenhouseStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Builder
@Getter
@AllArgsConstructor
@NoArgsConstructor
public class GreenhouseResponse {
    private Long id;
    private String code;
    private String name;
    private String location;
    private BigDecimal gpsLat;
    private BigDecimal gpsLng;
    private BigDecimal areaSqm;
    private GreenhouseStatus status;
    private Long batchCount;
    private Boolean active;
    private Long version;
    private Long createdAt;
    private Long updatedAt;
}
