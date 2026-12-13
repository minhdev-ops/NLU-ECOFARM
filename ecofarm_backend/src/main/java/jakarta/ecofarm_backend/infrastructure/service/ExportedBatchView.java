package jakarta.ecofarm_backend.infrastructure.service;

import java.math.BigDecimal;

public record ExportedBatchView(
        Long batchId,
        String batchCode,
        String status,
        String greenhouseName,
        String varietyName,
        Long actualHarvestDate,
        Long activatedAt,
        Long packageId,
        String packageCode,
        BigDecimal weightKg,
        Integer unitCount,
        int qrTotal,
        int qrPrinted,
        int qrGenerated,
        int qrSuperseded,
        int reprintTotal,
        String anchorStatus,
        String privateTxHash,
        String publicTxHash
) {}
