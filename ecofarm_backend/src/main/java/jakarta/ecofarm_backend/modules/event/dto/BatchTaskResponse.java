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
    private Long assignedAt;
    private Long dueDate;
    private Long completedAt;
    private String status;
    @Positive
    private Long eventId;
    @Positive
    private Long completionEventId;
}
