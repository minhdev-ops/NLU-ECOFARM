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
public class AnchorData {
    private Long id;
    private Long snapshotId;
    private String chainName;
    private String blockchainTxHash;
    private Long blockNumber;
    private String status;
    private Long anchoredAt;
    private String explorerUrl;
    private Integer requiredConfirmations;
}
