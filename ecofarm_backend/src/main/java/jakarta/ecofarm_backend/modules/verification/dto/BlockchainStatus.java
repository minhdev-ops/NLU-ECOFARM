package jakarta.ecofarm_backend.modules.verification.dto;

import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Setter
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BlockchainStatus {
    boolean anchored;
    String chainName;
    String rootHash;
    String blockchainTxHash;
    @Positive
    Long anchoredAt;
    String explorerUrl;
    String status;
    Integer eventCount;
    @Positive
    Long blockNumber;
    String privateTxHash;
    Long privateBlockNumber;
    String privateStatus;
    String publicTxHash;
    Long publicBlockNumber;
    String publicStatus;
    String publicExplorerUrl;
}
