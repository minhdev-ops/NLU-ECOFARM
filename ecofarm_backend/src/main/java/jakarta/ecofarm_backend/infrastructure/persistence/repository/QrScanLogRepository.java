package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrScanLog;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Stateless
public class QrScanLogRepository {

    @PersistenceContext
    private EntityManager em;

    public void persist(QrScanLog log) {
        em.persist(log);
    }

    public long countDistinctIpSince(Long qrCodeId, long sinceEpochMillis) {
        Long cnt = em.createQuery(
                        "select count(distinct s.scannerIp) from QrScanLog s where s.qrCode.id = :qrCodeId and s.scannedAt >= :since and s.scannerIp is not null",
                        Long.class)
                .setParameter("qrCodeId", qrCodeId)
                .setParameter("since", sinceEpochMillis)
                .getSingleResult();
        return cnt != null ? cnt : 0L;
    }

    public long countByQrCodeId(Long qrCodeId) {
        Long cnt = em.createQuery(
                        "select count(s) from QrScanLog s where s.qrCode.id = :qrCodeId",
                        Long.class)
                .setParameter("qrCodeId", qrCodeId)
                .getSingleResult();
        return cnt != null ? cnt : 0L;
    }

    public long countByPackageId(Long packageId) {
        Long cnt = em.createQuery(
                        "select count(s) from QrScanLog s where s.qrCode.pkg.id = :packageId",
                        Long.class)
                .setParameter("packageId", packageId)
                .getSingleResult();
        return cnt != null ? cnt : 0L;
    }

    public Long findLastScannedAtByQrCodeId(Long qrCodeId) {
        return em.createQuery(
                        "select max(s.scannedAt) from QrScanLog s where s.qrCode.id = :qrCodeId",
                        Long.class)
                .setParameter("qrCodeId", qrCodeId)
                .getSingleResult();
    }
}
