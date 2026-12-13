package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.AuditLog;

import java.math.BigDecimal;
import java.util.List;

public interface PackagingService {

    ActivationResult activateBatch(Long batchId, Integer unitCount, BigDecimal weightKg, String notes, Long version, Long actorId);

    default ActivationResult activateBatch(Long batchId, Integer unitCount, BigDecimal weightKg, String notes, Long version, Long actorId, Boolean publishPublic) {
        return activateBatch(batchId, unitCount, weightKg, notes, version, actorId);
    }

    QrExportResult prepareQrExport(Long batchId, boolean reprint, Integer fromSerial, Integer toSerial, String format);

    QrLabelView previewQrLabel(Long batchId, Integer serial);

    List<QrLabelView> listQrLabels(Long batchId);

    QrCodePageResult findQrCodesPage(Long batchId, int page, int size, String keyword);

    ExportedBatchPageResult findExportedBatches(String batchCodeFilter, Long lastIndex, int limit);

    List<AuditLog> findQrExportHistory(Long batchId);

    ExtraQrResult generateExtraQrCodes(Long batchId, int extraCount, String reason, Long actorId);
}
