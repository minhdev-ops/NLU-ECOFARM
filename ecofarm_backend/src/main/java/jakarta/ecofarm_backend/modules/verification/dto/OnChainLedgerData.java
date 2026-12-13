package jakarta.ecofarm_backend.modules.verification.dto;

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
public class OnChainLedgerData {
    private String chain;
    private String chainDisplayName;
    private String txHash;
    private String status;
    private Long blockNumber;
    private Long confirmations;
    private Long gasUsed;
    private String from;
    private String to;
    private String explorerUrl;
    private String rawInputHex;
    private String decodedPayload;
    private String extractedRoot;
    private String error;
}
