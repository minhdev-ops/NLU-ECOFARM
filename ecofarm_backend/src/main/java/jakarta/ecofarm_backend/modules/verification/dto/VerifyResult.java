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
public class VerifyResult {
    String code;
    String result;
    String storedRoot;
    String computedRoot;
    String onChainRoot;
    String blockchainTxHash;
    @Positive
    Long blockNumber;
    @Positive
    Long anchoredAt;
    String explorerUrl;
    String chainName;
    Integer confirmations;
    Integer requiredConfirmations;
    Long snapshotId;
    boolean recalled;
    @Positive
    long checkedAt;
    String message;
}
