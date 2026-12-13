package jakarta.ecofarm_backend.infrastructure.persistence.repository.impl;

import jakarta.ecofarm_backend.common.enums.TaskStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.BatchTask;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.BatchTaskRepository;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.List;
import java.util.Optional;

@Stateless
public class BatchTaskRepositoryImpl implements BatchTaskRepository {

    @PersistenceContext
    private EntityManager em;

    @Override
    public BatchTask save(BatchTask task) {
        if (task.getId() == null) {
            em.persist(task);
            return task;
        }
        return em.merge(task);
    }

    @Override
    public Optional<BatchTask> findById(Long id) {
        List<BatchTask> rows = em.createQuery(
                "select distinct t from BatchTask t left join fetch t.batch left join fetch t.worker left join fetch t.assignedBy left join fetch t.event left join fetch t.completionEvent where t.id = :id",
                BatchTask.class).setParameter("id", id).getResultList();
        return rows.stream().findFirst();
    }

    @Override
    public Optional<BatchTask> findByCompletionEventId(Long completionEventId) {
        if (completionEventId == null) {
            return Optional.empty();
        }
        List<BatchTask> rows = em.createQuery(
                "select distinct t from BatchTask t left join fetch t.batch left join fetch t.worker left join fetch t.completionEvent "
                        + "where t.completionEvent.id = :eventId and (t.isActive is null or t.isActive = true)",
                BatchTask.class).setParameter("eventId", completionEventId).getResultList();
        return rows.stream().findFirst();
    }

    @Override
    public boolean existsByCompletionEventId(Long completionEventId) {
        if (completionEventId == null) {
            return false;
        }
        return em.createQuery(
                "select count(t) > 0 from BatchTask t where t.completionEvent.id = :eventId and (t.isActive is null or t.isActive = true)",
                Boolean.class).setParameter("eventId", completionEventId).getSingleResult();
    }

    @Override
    public List<BatchTask> findPageByBatchId(Long batchId, Long workerId, Long lastIndex, TaskStatus status, int limit) {
        StringBuilder jpql = new StringBuilder(
                "select distinct t from BatchTask t "
                        + "left join fetch t.worker "
                        + "left join fetch t.assignedBy "
                        + "left join fetch t.event "
                        + "left join fetch t.completionEvent "
                        + "where t.batch.id = :batchId and (t.isActive is null or t.isActive = true)");
        if (workerId != null) {
            jpql.append(" and t.worker.id = :workerId");
        }
        if (status != null) {
            jpql.append(" and t.status = :status");
        }
        if (lastIndex != null && lastIndex > 0) {
            jpql.append(" and t.id < :lastIndex");
        }
        jpql.append(" order by t.id desc");

        var query = em.createQuery(jpql.toString(), BatchTask.class)
                .setParameter("batchId", batchId)
                .setMaxResults(limit);
        if (workerId != null) {
            query.setParameter("workerId", workerId);
        }
        if (status != null) {
            query.setParameter("status", status);
        }
        if (lastIndex != null && lastIndex > 0) {
            query.setParameter("lastIndex", lastIndex);
        }
        return query.getResultList();
    }

    @Override
    public List<BatchTask> findByBatchAndStatus(Long batchId, TaskStatus status) {
        return em.createQuery(
                "select t from BatchTask t where t.batch.id = :batchId and t.status = :status and (t.isActive is null or t.isActive = true)",
                BatchTask.class)
                .setParameter("batchId", batchId)
                .setParameter("status", status)
                .getResultList();
    }
}
