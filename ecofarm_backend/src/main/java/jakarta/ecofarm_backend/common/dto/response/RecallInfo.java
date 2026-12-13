package jakarta.ecofarm_backend.common.dto.response;

import jakarta.validation.constraints.Positive;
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
public class RecallInfo {

    private String recallReason;
    @Positive
    private Long initiatedAt;
    private Long completedAt;
    private Integer affectedQuantity;
    private String notes;
}
