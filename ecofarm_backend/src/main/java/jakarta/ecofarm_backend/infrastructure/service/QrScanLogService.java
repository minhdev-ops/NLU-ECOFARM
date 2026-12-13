package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrScanLog;

public interface QrScanLogService {

    void persist(QrScanLog log);

    void recordScan(QrCode qrCode, String scannerIp, String userAgent, long scannedAt);

    long countDistinctIpSince(Long qrCodeId, long sinceEpochMillis);

    long countByQrCodeId(Long qrCodeId);

    long countByPackageId(Long packageId);
}
