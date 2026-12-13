package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotData {

    private Long id;
    private String rootHash;
    private Integer eventCount;
    private Long snapshotAt;
    private String metadata;

    public SnapshotData(Long id, String rootHash, Integer eventCount, Long snapshotAt) {
        this.id = id;
        this.rootHash = rootHash;
        this.eventCount = eventCount;
        this.snapshotAt = snapshotAt;
    }
}
