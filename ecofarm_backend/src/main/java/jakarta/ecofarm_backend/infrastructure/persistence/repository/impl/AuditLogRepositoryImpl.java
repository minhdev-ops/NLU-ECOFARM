package jakarta.ecofarm_backend.infrastructure.persistence.repository.impl;

import jakarta.ecofarm_backend.common.dto.request.AuditLogCriteria;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.AuditLog;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.AuditLogRepository;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.util.Collection;
import java.util.List;

@Stateless
public class AuditLogRepositoryImpl implements AuditLogRepository {

    @PersistenceContext
    private EntityManager em;

    @Override
    public void persist(AuditLog log) {
        em.persist(log);
    }

    @Override
    public AuditLog findById(Long id) {
        return em.find(AuditLog.class, id);
    }

    @Override
    public List<AuditLog> findByEntityAndEntityIdInOrderByIdDesc(String entityType, Collection<Long> entityIds, int limit) {
        if (entityIds == null || entityIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(
                        "select a from AuditLog a left join fetch a.actor "
                                + "where a.entityType = :entityType and a.entityId in :entityIds "
                                + "order by a.id desc",
                        AuditLog.class)
                .setParameter("entityType", entityType)
                .setParameter("entityIds", entityIds)
                .setMaxResults(limit)
                .getResultList();
    }

    private static final String SEARCH_WHERE = """
            WHERE (:actorId IS NULL OR a.actor.id = :actorId)
              AND (:action IS NULL OR a.action = :action)
              AND (:entityType IS NULL OR a.entityType = :entityType)
              AND (:from IS NULL OR a.createdAt >= :from)
              AND (:to IS NULL OR a.createdAt <= :to)
              AND (:keyword IS NULL OR LOWER(a.changes) LIKE :keyword
                   OR a.actor.id IN (SELECT u.id FROM User u
                                     WHERE LOWER(u.fullName) LIKE :keyword
                                        OR LOWER(u.email) LIKE :keyword))
            """;

    @Override
    public List<AuditLog> search(AuditLogCriteria criteria) {
        TypedQuery<AuditLog> query = em.createQuery(
                "select a from AuditLog a left join fetch a.actor " + SEARCH_WHERE + " order by a.id desc",
                AuditLog.class);
        bind(query, criteria);
        query.setFirstResult(criteria.pageIndex() * criteria.pageSize());
        query.setMaxResults(criteria.pageSize());
        return query.getResultList();
    }

    @Override
    public long count(AuditLogCriteria criteria) {
        TypedQuery<Long> query = em.createQuery(
                "select count(a) from AuditLog a " + SEARCH_WHERE, Long.class);
        bind(query, criteria);
        return query.getSingleResult();
    }

    @Override
    public List<String> findDistinctActions() {
        return em.createQuery("select distinct a.action from AuditLog a order by a.action", String.class)
                .getResultList();
    }

    @Override
    public List<AuditLog> findByEntityAndEntityIdOrderByIdDesc(String entityType, Long entityId, int limit) {
        return em.createQuery(
                        "select a from AuditLog a left join fetch a.actor "
                                + "where a.entityType = :entityType and a.entityId = :entityId order by a.id desc",
                        AuditLog.class)
                .setParameter("entityType", entityType)
                .setParameter("entityId", entityId)
                .setMaxResults(limit)
                .getResultList();
    }

    @Override
    public List<String> findDistinctEntities() {
        return em.createQuery("select distinct a.entityType from AuditLog a where a.entityType is not null order by a.entityType", String.class)
                .getResultList();
    }

    private void bind(TypedQuery<?> query, AuditLogCriteria criteria) {
        query.setParameter("actorId", criteria.getActorId());
        query.setParameter("action", criteria.getActionFilter().orElse(null));
        query.setParameter("entityType", criteria.getEntityFilter().orElse(null));
        query.setParameter("from", criteria.getFromFilter().orElse(null));
        query.setParameter("to", criteria.getToFilter().orElse(null));
        query.setParameter(
                "keyword",
                criteria.getKeywordFilter().map(v -> "%" + v.toLowerCase() + "%").orElse(null));
    }
}
