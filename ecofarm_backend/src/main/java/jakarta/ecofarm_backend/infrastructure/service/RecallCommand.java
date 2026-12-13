package jakarta.ecofarm_backend.infrastructure.service;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record RecallCommand(
        @NotBlank(message = "Lý do thu hồi là bắt buộc")
        @JsonAlias("reason")
        String recallReason,
        @Positive
        Integer affectedQuantity,
        @Size(max = 1000)
        String notes
) {
    public RecallCommand(String recallReason) {
        this(recallReason, null, null);
    }
}
