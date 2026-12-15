package jakarta.ecofarm_backend.modules.event.dto;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Map;

@Builder
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class EventResponse {

    @Positive
    private Long id;
    @Positive
    private Long batchId;
    private Integer seq;
    private String eventType;
    private String status;
    private String reviewStatus;
    private Map<String, Object> data;
    private String notes;
    @Size(max = 66)
    private String eventHash;
    private String prevHash;
    private String merkleProof;
    @Positive
    private Long recordedById;
    @Size(max = 255)
    private String recordedByName;
    private String occurredAt;
    private String recordedAt;
    @Positive
    private Long reviewedById;
    private String reviewedAt;
    @Positive
    private Long amendsEventId;
    private String amendReason;
    @Size(max = 64)
    private String batchCode;
    @Positive
    private Long greenhouseId;
    @Size(max = 128)
    private String greenhouseName;
    @Positive
    private Long pendingApproverId;
    @Positive
    private Long assignerId;
    private Boolean assignerActive;
    private Long taskId;
}
