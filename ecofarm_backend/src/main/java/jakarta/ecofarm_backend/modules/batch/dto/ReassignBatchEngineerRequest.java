package jakarta.ecofarm_backend.modules.batch.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ReassignBatchEngineerRequest {

    @NotNull(message = "Engineer ID is required")
    @Positive(message = "Engineer ID must be positive")
    private Long engineerId;

    @Size(max = 500, message = "Reason must be at most 500 characters")
    private String reason;

    @PositiveOrZero(message = "Version must be zero or positive")
    private Long version;
}
