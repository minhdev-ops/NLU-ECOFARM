package jakarta.ecofarm_backend.infrastructure.persistence.repository.impl;

import jakarta.ecofarm_backend.common.dto.request.EventPageCriteria;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.CultivationEventRepository;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

import java.util.List;
import java.util.Optional;

@Stateless
public class CultivationEventRepositoryImpl implements CultivationEventRepository {

    private static final String UNANCHORED_CONDITION =
            "e.merkleProof is null and (e.reviewStatus is null or e.reviewStatus <> :rejectedStatus)";

    @PersistenceContext
    private EntityManager em;

    @Override
    public List<CultivationEvent> findByBatchIdOrderBySeqAsc(Long batchId) {
        return em.createQuery(
                        "select e from CultivationEvent e where e.batch.id = :batchId and (e.isActive is null or e.isActive = true) order by e.seq asc, e.id asc",
                        CultivationEvent.class)
                .setParameter("batchId", batchId)
                .getResultList();
    }

    @Override
    public List<CultivationEvent> findPage(EventPageCriteria criteria) {
        Long batchId = criteria.getBatchId();
        Long lastIndex = criteria.getLastIndex();
        EventReviewStatus reviewStatus = criteria.getReviewStatus();
        StringBuilder jpql = new StringBuilder(
                "select distinct e from CultivationEvent e left join fetch e.batch left join fetch e.batch.greenhouse left join fetch e.recordedBy"
                        + " where e.batch.id = :batchId and (e.isActive is null or e.isActive = true)");
        if (lastIndex != null) {
            jpql.append(" and e.id < :lastIndex");
        }
        if (reviewStatus != null) {
            jpql.append(" and e.reviewStatus = :reviewStatus");
        }
        jpql.append(" order by e.id desc");
        Query query = em.createQuery(jpql.toString(), CultivationEvent.class)
                .setParameter("batchId", batchId)
                .setMaxResults(criteria.getLimit());
        if (lastIndex != null) {
            query.setParameter("lastIndex", lastIndex);
        }
        if (reviewStatus != null) {
            query.setParameter("reviewStatus", reviewStatus);
        }
        return query.getResultList();
    }

    @Override
    public List<CultivationEvent> findReviewPage(Long greenhouseId, EventPageCriteria criteria) {
        Long lastIndex = criteria.getLastIndex();
        EventReviewStatus reviewStatus = criteria.getReviewStatus();
        Long ownerEngineerId = criteria.getOwnerEngineerId();
        StringBuilder jpql = new StringBuilder(
                "select distinct e from CultivationEvent e left join fetch e.batch left join fetch e.batch.greenhouse left join fetch e.batch.createdBy left join fetch e.batch.assignedEngineer left join fetch e.recordedBy"
                        + " where (e.isActive is null or e.isActive = true)");
        if (reviewStatus != null) {
            jpql.append(" and e.reviewStatus = :reviewStatus");

            if (reviewStatus == EventReviewStatus.UNREVIEWED) {
                jpql.append(" and (e.status is null or e.status <> :supersededStatus)");
                if (criteria.getExcludeRecordedById() != null) {
                    jpql.append(" and (e.recordedBy is null or e.recordedBy.id <> :excludeRecordedById)");
                }
            }
        }
        if (ownerEngineerId != null) {
            jpql.append(" and (e.pendingApprover.id = :ownerEngineerId or e.batch.assignedEngineer.id = :ownerEngineerId or (e.batch.assignedEngineer is null and e.batch.createdBy.id = :ownerEngineerId))");
        }
        if (lastIndex != null) {
            jpql.append(" and e.id < :lastIndex");
        }
        if (greenhouseId != null) {
            jpql.append(" and e.batch.greenhouse.id = :greenhouseId");
        }
        jpql.append(" order by e.id desc");
        Query query = em.createQuery(jpql.toString(), CultivationEvent.class)
                .setMaxResults(criteria.getLimit());
        if (reviewStatus != null) {
            query.setParameter("reviewStatus", reviewStatus);
            if (reviewStatus == EventReviewStatus.UNREVIEWED) {
                query.setParameter("supersededStatus", EventChainStatus.SUPERSEDED);
                if (criteria.getExcludeRecordedById() != null) {
                    query.setParameter("excludeRecordedById", criteria.getExcludeRecordedById());
                }
            }
        }
        if (ownerEngineerId != null) {
            query.setParameter("ownerEngineerId", ownerEngineerId);
        }
        if (lastIndex != null) {
            query.setParameter("lastIndex", lastIndex);
        }
        if (greenhouseId != null) {
            query.setParameter("greenhouseId", greenhouseId);
        }
        return query.getResultList();
    }

    @Override
    public Long countReviewPage(Long greenhouseId, EventReviewStatus reviewStatus, Long excludeRecordedById) {
        return countReviewPage(greenhouseId, reviewStatus, excludeRecordedById, null);
    }

    @Override
    public Long countReviewPage(Long greenhouseId, EventReviewStatus reviewStatus, Long excludeRecordedById, Long ownerEngineerId) {
        StringBuilder jpql = new StringBuilder(
                "select count(distinct e) from CultivationEvent e where (e.isActive is null or e.isActive = true)");
        if (reviewStatus != null) {
            jpql.append(" and e.reviewStatus = :reviewStatus");
            if (reviewStatus == EventReviewStatus.UNREVIEWED) {
                jpql.append(" and (e.status is null or e.status <> :supersededStatus)");
                if (excludeRecordedById != null) {
                    jpql.append(" and (e.recordedBy is null or e.recordedBy.id <> :excludeRecordedById)");
                }
            }
        }
        if (ownerEngineerId != null) {
            jpql.append(" and (e.pendingApprover.id = :ownerEngineerId or e.batch.assignedEngineer.id = :ownerEngineerId or (e.batch.assignedEngineer is null and e.batch.createdBy.id = :ownerEngineerId))");
        }
        if (greenhouseId != null) {
            jpql.append(" and e.batch.greenhouse.id = :greenhouseId");
        }
        Query query = em.createQuery(jpql.toString());
        if (reviewStatus != null) {
            query.setParameter("reviewStatus", reviewStatus);
            if (reviewStatus == EventReviewStatus.UNREVIEWED) {
                query.setParameter("supersededStatus", EventChainStatus.SUPERSEDED);
                if (excludeRecordedById != null) {
                    query.setParameter("excludeRecordedById", excludeRecordedById);
                }
            }
        }
        if (ownerEngineerId != null) {
            query.setParameter("ownerEngineerId", ownerEngineerId);
        }
        if (greenhouseId != null) {
            query.setParameter("greenhouseId", greenhouseId);
        }
        return (Long) query.getSingleResult();
    }

    @Override
    public CultivationEvent save(CultivationEvent event) {
        if (event.getId() == null) {
            em.persist(event);
            return event;
        }
        return em.merge(event);
    }

    @Override
    public Optional<CultivationEvent> findById(Long id) {
        List<CultivationEvent> rows = em.createQuery(
                "select distinct e from CultivationEvent e left join fetch e.batch left join fetch e.batch.greenhouse left join fetch e.batch.createdBy left join fetch e.batch.assignedEngineer left join fetch e.recordedBy where e.id = :id",
                CultivationEvent.class).setParameter("id", id).getResultList();
        return rows.stream().findFirst();
    }

    @Override
    public List<CultivationEvent> findUnanchoredByBatchIdOrderBySeqAsc(Long batchId) {
        return em.createQuery(
                        "select e from CultivationEvent e where e.batch.id = :batchId and (e.isActive is null or e.isActive = true) and e.status = :status and "
                                + UNANCHORED_CONDITION + " order by e.seq asc, e.id asc",
                        CultivationEvent.class)
                .setParameter("batchId", batchId)
                .setParameter("status", EventChainStatus.CONFIRMED)
                .setParameter("rejectedStatus", EventReviewStatus.REJECTED)
                .getResultList();
    }

    @Override
    public List<CultivationEvent> findUnanchoredConfirmedEvents() {
        return em.createQuery(
                        "select e from CultivationEvent e where (e.isActive is null or e.isActive = true) and e.status = :status and "
                                + UNANCHORED_CONDITION + " order by e.batch.id asc, e.seq asc, e.id asc",
                        CultivationEvent.class)
                .setParameter("status", EventChainStatus.CONFIRMED)
                .setParameter("rejectedStatus", EventReviewStatus.REJECTED)
                .getResultList();
    }

    @Override
    public List<Long> findBatchIdsWithUnanchoredEvents() {
        return em.createQuery(
                        "select distinct e.batch.id from CultivationEvent e where (e.isActive is null or e.isActive = true) and e.status = :status and "
                                + UNANCHORED_CONDITION + " and e.batch.id is not null",
                        Long.class)
                .setParameter("status", EventChainStatus.CONFIRMED)
                .setParameter("rejectedStatus", EventReviewStatus.REJECTED)
                .getResultList();
    }

    @Override
    public Optional<CultivationEvent> findTopByBatchIdOrderBySeqDesc(Long batchId) {
        List<CultivationEvent> rows = em.createQuery(
                        "select e from CultivationEvent e where e.batch.id = :batchId and (e.isActive is null or e.isActive = true) order by e.seq desc, e.id desc",
                        CultivationEvent.class)
                .setParameter("batchId", batchId)
                .setMaxResults(1)
                .getResultList();
        return rows.stream().findFirst();
    }

    @Override
    public Optional<CultivationEvent> findLatestAmendment(Long originalEventId) {
        List<CultivationEvent> rows = em.createQuery(
                        "select e from CultivationEvent e where e.amendsEvent.id = :originalEventId and "
                                + "(e.isActive is null or e.isActive = true) and (e.status is null or e.status <> :supersededStatus)"
                                + " order by e.id desc",
                        CultivationEvent.class)
                .setParameter("originalEventId", originalEventId)
                .setParameter("supersededStatus", EventChainStatus.SUPERSEDED)
                .setMaxResults(1)
                .getResultList();
        return rows.stream().findFirst();
    }
}
