package jakarta.ecofarm_backend.modules.blockchain.dto;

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
public class DailyAnchorRunResponse {
    private int batchesScanned;
    private int batchesAnchored;
    private int totalEventsAnchored;
    private List<Long> snapshotIds;
    private List<String> errors;
}
