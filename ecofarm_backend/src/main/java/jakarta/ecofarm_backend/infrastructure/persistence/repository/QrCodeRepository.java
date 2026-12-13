package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import jakarta.ecofarm_backend.common.enums.QrCodeStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.util.List;

@Stateless
public class QrCodeRepository {

    @PersistenceContext
    private EntityManager em;

    public void persist(QrCode qrCode) {
        em.persist(qrCode);
    }

    public QrCode merge(QrCode qrCode) {
        return em.merge(qrCode);
    }

    public QrCode findByCode(String code) {
        List<QrCode> results = em.createQuery(
                        "select q from QrCode q left join fetch q.pkg left join fetch q.pkg.batch where q.qrCode = :code",
                        QrCode.class)
                .setParameter("code", code)
                .setMaxResults(1)
                .getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

    public boolean existsByCode(String code) {
        Long cnt = em.createQuery("select count(q) from QrCode q where q.qrCode = :code", Long.class)
                .setParameter("code", code)
                .getSingleResult();
        return cnt != null && cnt > 0;
    }

    public List<QrCode> findByPackageIdOrderByIdAsc(Long packageId) {
        return em.createQuery(
                        "select q from QrCode q where q.pkg.id = :packageId order by q.id asc",
                        QrCode.class)
                .setParameter("packageId", packageId)
                .getResultList();
    }

    public int countByPackageId(Long packageId) {
        Long cnt = em.createQuery("select count(q) from QrCode q where q.pkg.id = :packageId", Long.class)
                .setParameter("packageId", packageId)
                .getSingleResult();
        return cnt != null ? cnt.intValue() : 0;
    }

    public int countByPackageIdAndStatus(Long packageId, QrCodeStatus status) {
        Long cnt = em.createQuery(
                        "select count(q) from QrCode q where q.pkg.id = :packageId and q.status = :status",
                        Long.class)
                .setParameter("packageId", packageId)
                .setParameter("status", status)
                .getSingleResult();
        return cnt != null ? cnt.intValue() : 0;
    }

    public List<QrCode> findPageByPackageId(Long packageId, String keyword, int offset, int limit) {
        TypedQuery<QrCode> query = em.createQuery(pageQuery(keyword, false), QrCode.class)
                .setFirstResult(offset)
                .setMaxResults(limit);
        bindPageParams(query, packageId, keyword);
        return query.getResultList();
    }

    public long countPageByPackageId(Long packageId, String keyword) {
        TypedQuery<Long> query = em.createQuery(pageQuery(keyword, true), Long.class);
        bindPageParams(query, packageId, keyword);
        return query.getSingleResult();
    }

    private String pageQuery(String keyword, boolean counting) {
        StringBuilder jpql = new StringBuilder(
                counting ? "select count(q) from QrCode q where q.pkg.id = :packageId"
                        : "select q from QrCode q where q.pkg.id = :packageId");
        if (keyword != null) {
            jpql.append(" and lower(q.qrCode) like :keyword");
        }
        if (!counting) {
            jpql.append(" order by q.id asc");
        }
        return jpql.toString();
    }

    private void bindPageParams(TypedQuery<?> query, Long packageId, String keyword) {
        query.setParameter("packageId", packageId);
        if (keyword != null) {
            query.setParameter("keyword", "%" + keyword.toLowerCase() + "%");
        }
    }
}
