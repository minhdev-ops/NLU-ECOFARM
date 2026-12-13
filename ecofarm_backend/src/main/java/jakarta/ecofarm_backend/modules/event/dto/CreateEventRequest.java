package jakarta.ecofarm_backend.modules.event.dto;

import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Map;

@Getter
@Setter
@NoArgsConstructor
public class CreateEventRequest {

    @NotNull
    private EventType eventType;

    private Integer schemaVersion;

    @Size(max = 64, message = "occurredAt must be at most 64 characters")
    private String occurredAt;

    @Size(max = 50, message = "Event data must have at most 50 fields")
    private Map<String, Object> data;

    @Size(max = 1000, message = "Notes must be at most 1000 characters")
    private String notes;
}
