package jakarta.ecofarm_backend.modules.verification.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VarietyInfo {
    private String name;
    private String description;
    private Integer growthCycleDays;
}
