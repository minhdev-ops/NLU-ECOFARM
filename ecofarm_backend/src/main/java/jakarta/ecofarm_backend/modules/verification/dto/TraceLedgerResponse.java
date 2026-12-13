package jakarta.ecofarm_backend.modules.verification.dto;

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
public class TraceLedgerResponse {
    private String code;
    private String batchCode;
    private String rootHash;
    private OnChainLedgerData publicLedger;
    private OnChainLedgerData privateLedger;
    private List<EventLedgerEntry> eventLedgers;
    private long fetchedAt;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EventLedgerEntry {
        private Integer seq;
        private String eventType;
        private String eventHash;
        private String prevHash;
        private String txHash;
        private OnChainLedgerData onChain;
    }
}
