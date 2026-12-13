package jakarta.ecofarm_backend.infrastructure.persistence.repository;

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
public class RecallData {
    private String recallReason;
    private Long initiatedAt;
    private Long completedAt;
    private Integer affectedQuantity;
    private String notes;
}
