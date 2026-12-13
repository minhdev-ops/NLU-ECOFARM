package jakarta.ecofarm_backend.infrastructure.service;

public record AnchorStatusView(
        Long batchId,
        String batchStatus,
        SnapshotInfo snapshot,
        PrivateChainInfo privateChain,
        PublicChainInfo publicChain,
        Integer attempts,
        String lastError,
        Long nextAttemptAt
) {
    public record SnapshotInfo(
            Long id,
            String rootHash,
            Integer eventCount,
            Long snapshotAt
    ) {}

    public record PrivateChainInfo(
            boolean finalized,
            String txHash
    ) {}

    public record PublicChainInfo(
            Long id,
            Long snapshotId,
            String chainName,
            String blockchainTxHash,
            Long blockNumber,
            int confirmations,
            String status,
            String explorerUrl,
            Long anchoredAt,
            int requiredConfirmations
    ) {}
}
