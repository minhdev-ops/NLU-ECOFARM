package jakarta.ecofarm_backend.infrastructure.service;

import lombok.Builder;

import java.util.List;

public interface TraceService {

    TraceView load(String code);

    VerifyResultView verify(String code, TraceView view);

    ProofBundleView buildProof(TraceView view);

    TraceView.AnchorView selectAnchor(List<TraceView.AnchorView> anchors);

    String chainDisplayName(String chainName);

    String explorerUrl(TraceView.AnchorView anchor);

    ScanResultView recordScan(String code, String clientIp, String userAgent, int maxScanCount, int distinctIpThreshold, int windowMinutes);

    LedgerInspectView inspectLedger(String code, TraceView view);

    OnChainTxView inspectTransaction(String txHash, String chain);

    static boolean isQrExpired(long iatEpochSeconds, long nowEpochSeconds, int expiryDays) {
        return nowEpochSeconds > iatEpochSeconds + (long) expiryDays * 86400L;
    }

    @Builder
    record ScanResultView(
            int scanCount,
            long lastScannedAt,
            boolean suspicious,
            String warningMessage
    ) {}

    @Builder
    record VerifyResultView(
            String code,
            String result,
            String storedRoot,
            String computedRoot,
            String onChainRoot,
            String blockchainTxHash,
            Long blockNumber,
            Long anchoredAt,
            String explorerUrl,
            String chainName,
            Integer confirmations,
            Integer requiredConfirmations,
            Long snapshotId,
            boolean recalled,
            long checkedAt,
            String message
    ) {}

    @Builder
    record OnChainTxView(
            String chain,
            String chainDisplayName,
            String txHash,
            String status,
            Long blockNumber,
            Long confirmations,
            Long gasUsed,
            String from,
            String to,
            String explorerUrl,
            String rawInputHex,
            String decodedPayload,
            String extractedRoot,
            String error
    ) {}

    @Builder
    record EventLedgerEntryView(
            Integer seq,
            String eventType,
            String eventHash,
            String prevHash,
            String txHash,
            OnChainTxView onChain
    ) {}

    @Builder
    record LedgerInspectView(
            String code,
            String batchCode,
            String rootHash,
            OnChainTxView publicLedger,
            OnChainTxView privateLedger,
            List<EventLedgerEntryView> eventLedgers,
            long fetchedAt
    ) {}
}
