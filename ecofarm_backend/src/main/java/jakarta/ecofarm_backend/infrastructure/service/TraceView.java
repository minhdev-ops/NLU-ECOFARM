package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.common.enums.QcRecordStatus;

import java.math.BigDecimal;
import java.util.List;

public record TraceView(
        String qrCode,
        String qrStatus,
        Long generatedAt,
        Long activatedAt,
        String packageCode,
        BigDecimal weightKg,
        Integer unitCount,
        Long batchId,
        String batchCode,
        String batchStatus,
        Long startDate,
        Long expectedHarvestDate,
        Long actualHarvestDate,
        Integer quantityPlanted,
        Long greenhouseId,
        String greenhouseName,
        String greenhouseLocation,
        String varietyName,
        String varietyDescription,
        Integer growthCycleDays,
        List<CertificateView> certificates,
        List<EventView> timeline,
        MetricView metrics,
        String rootHash,
        Integer eventCount,
        Long snapshotId,
        String snapshotMetadata,
        List<AnchorView> anchors,
        List<RecallView> recalls,
        Boolean batchActive,
        Boolean recalled
) {
    public record CertificateView(
            String certificateType,
            String issuer,
            Long issueDate,
            Long expiryDate,
            String certificateUrl
    ) {}

    public record EventView(
            Integer seq,
            String eventType,
            String status,
            Long recordedAt,
            String eventHash,
            String prevHash,
            String actorRef,
            String actorName,
            String notes,
            String eventData,
            String besuTxHash,
            Long besuBlockNumber,
            List<String> merkleProof
    ) {}

    public record MetricView(
            QcRecordStatus status,
            Integer sampleSize,
            Integer passCount,
            Integer failCount,
            String testResults,
            Long inspectedAt
    ) {}

    public record AnchorView(
            Long id,
            Long snapshotId,
            String chainName,
            String blockchainTxHash,
            Long blockNumber,
            String status,
            Long anchoredAt,
            String explorerUrl,
            Integer requiredConfirmations
    ) {}

    public record RecallView(
            String recallReason,
            Long initiatedAt,
            Long completedAt,
            Integer affectedQuantity,
            String notes
    ) {}
}
