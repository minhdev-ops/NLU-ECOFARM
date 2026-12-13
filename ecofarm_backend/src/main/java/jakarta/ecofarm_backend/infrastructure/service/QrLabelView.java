package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.common.enums.QrCodeStatus;

public record QrLabelView(
        Long batchId,
        String batchCode,
        Long packageId,
        Integer serial,
        String qrCode,
        QrCodeStatus status,
        Long generatedAt,
        Long activatedAt,
        String traceUrl
) {}
