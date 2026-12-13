package jakarta.ecofarm_backend.modules.verification.dto;

import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventData {

    private Integer seq;
    private String eventType;
    private String status;
    @Positive
    private Long recordedAt;
    private String eventHash;
    private String prevHash;
    private String actorRef;
    private String actorName;
    private String notes;
    private String eventData;
    private String besuTxHash;
    private Long besuBlockNumber;
    private List<String> merkleProof;

    public EventData(Integer seq, String eventType, String status, Long recordedAt, String eventHash, Long recordedById) {
        this.seq = seq;
        this.eventType = eventType;
        this.status = status;
        this.recordedAt = recordedAt;
        this.eventHash = eventHash;
        this.actorRef = recordedById != null ? "usr_" + recordedById : null;
    }
}
