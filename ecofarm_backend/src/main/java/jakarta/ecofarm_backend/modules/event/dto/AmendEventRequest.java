package jakarta.ecofarm_backend.modules.event.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.ecofarm_backend.common.enums.AmendReason;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Map;

@Getter
@Setter
@NoArgsConstructor
public class AmendEventRequest {

    @Size(max = 64, message = "occurredAt must be at most 64 characters")
    private String occurredAt;

    @Size(max = 50, message = "Event data must have at most 50 fields")
    private Map<String, Object> data;

    @NotNull
    @JsonAlias("reasonCode")
    private AmendReason amendReason;

    @Size(max = 1000, message = "Notes must be at most 1000 characters")
    @JsonAlias("note")
    private String notes;
}
