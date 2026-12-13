package jakarta.ecofarm_backend.modules.event.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class CreateTaskRequest {

    @Positive
    @NotNull
    private Long workerId;

    @NotNull
    private EventType taskType;

    @Positive
    private Long dueDate;

    @Size(max = 1000, message = "Description must be at most 1000 characters")
    @JsonAlias("note")
    private String description;
}
