package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.PackageEntity;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;

import java.util.List;
import java.util.Map;

public record QrCodePageResult(
        Batch batch,
        PackageEntity pkg,
        List<QrCode> codes,
        long total,
        long totalCodes,
        long printedCodes,
        long totalScans,
        Map<Long, Long> scanCountByQrId,
        Map<Long, Long> lastScannedAtByQrId,
        Map<Long, Integer> serialByQrId
) {}
