package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.PackageEntity;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;

import java.util.List;
import java.util.Map;

public record ExtraQrResult(
        Batch batch,
        PackageEntity pkg,
        int previousUnitCount,
        int addedCount,
        int totalUnitCount,
        String reason,
        List<QrCode> extraCodes,
        Map<String, Object> auditDetail
) {}
