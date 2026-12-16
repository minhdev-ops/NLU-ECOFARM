package jakarta.ecofarm_backend.modules.event.dto;

import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Builder
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class BatchTaskResponse {

    private Long id;
    @Positive
    private Long batchId;
    @Positive
    private Long workerId;
    private String workerName;
    private String taskType;
    private String description;
    @Positive
    private Long assignedById;
    private String assignedAt;
    private String dueDate;
    private String completedAt;
    private String status;
    @Positive
    private Long eventId;
    @Positive
    private Long completionEventId;
}
