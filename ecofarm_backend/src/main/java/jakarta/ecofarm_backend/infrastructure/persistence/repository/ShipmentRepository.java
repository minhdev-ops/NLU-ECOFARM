package jakarta.ecofarm_backend.infrastructure.persistence.repository;

import jakarta.ecofarm_backend.common.enums.ShipmentStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Shipment;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.util.List;

@Stateless
public class ShipmentRepository {

    @PersistenceContext
    private EntityManager em;

    public void persist(Shipment shipment) {
        em.persist(shipment);
    }

    public Shipment merge(Shipment shipment) {
        return em.merge(shipment);
    }

    public Shipment findById(Long id) {
        List<Shipment> results = em.createQuery(
                        "select s from Shipment s "
                                + "left join fetch s.batch "
                                + "left join fetch s.batch.greenhouse "
                                + "left join fetch s.batch.variety "
                                + "where s.id = :id",
                        Shipment.class)
                .setParameter("id", id)
                .setMaxResults(1)
                .getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

    public List<Shipment> findPage(Long batchId, ShipmentStatus status, Long lastIndex, int limit) {
        StringBuilder jpql = new StringBuilder("""
                select s from Shipment s
                left join fetch s.batch
                left join fetch s.batch.greenhouse
                left join fetch s.batch.variety
                where (s.isActive is null or s.isActive = true)
                """);
        if (batchId != null) jpql.append(" and s.batch.id = :batchId");
        if (status != null) jpql.append(" and s.status = :status");
        jpql.append(" and (:lastIndex is null or s.id < :lastIndex) order by s.id desc");

        TypedQuery<Shipment> query = em.createQuery(jpql.toString(), Shipment.class)
                .setParameter("lastIndex", lastIndex)
                .setMaxResults(limit + 1);
        if (batchId != null) query.setParameter("batchId", batchId);
        if (status != null) query.setParameter("status", status);
        return query.getResultList();
    }

    public List<Shipment> findByBatchId(Long batchId) {
        return em.createQuery(
                        "select s from Shipment s "
                                + "left join fetch s.batch "
                                + "left join fetch s.batch.greenhouse "
                                + "left join fetch s.batch.variety "
                                + "where s.batch.id = :batchId "
                                + "and (s.isActive is null or s.isActive = true) order by s.id asc",
                        Shipment.class)
                .setParameter("batchId", batchId)
                .getResultList();
    }

    public long countActiveByBatchId(Long batchId) {
        Long count = em.createQuery(
                        "select count(s) from Shipment s where s.batch.id = :batchId "
                                + "and s.status <> :cancelled and (s.isActive is null or s.isActive = true)",
                        Long.class)
                .setParameter("batchId", batchId)
                .setParameter("cancelled", ShipmentStatus.CANCELLED)
                .getSingleResult();
        return count != null ? count : 0L;
    }
}
