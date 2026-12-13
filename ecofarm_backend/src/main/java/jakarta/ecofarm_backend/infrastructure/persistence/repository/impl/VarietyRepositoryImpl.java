package jakarta.ecofarm_backend.infrastructure.persistence.repository.impl;

import jakarta.ecofarm_backend.common.dto.request.VarietyCriteria;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Variety;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.VarietyRepository;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Stateless
public class VarietyRepositoryImpl implements VarietyRepository {

    @PersistenceContext
    private EntityManager em;

    private void appendActiveClause(StringBuilder jpql, VarietyCriteria criteria) {
        switch (criteria.getActiveMode()) {
            case "all" -> jpql.append(" WHERE 1 = 1");
            case "false" -> jpql.append(" WHERE v.isActive = false");
            default -> jpql.append(" WHERE (v.isActive IS NULL OR v.isActive = true)");
        }
    }

    private void appendFilters(StringBuilder jpql, VarietyCriteria criteria) {
        criteria.getKeywordFilter().ifPresent(value ->
                jpql.append(" AND (LOWER(COALESCE(v.code, '')) LIKE :keyword OR LOWER(v.name) LIKE :keyword OR LOWER(COALESCE(v.description, '')) LIKE :keyword)"));
    }

    private void bindFilters(TypedQuery<?> query, VarietyCriteria criteria) {
        criteria.getKeywordFilter().ifPresent(value -> query.setParameter("keyword", "%" + value.trim().toLowerCase() + "%"));
    }

    @Override
    public List<Variety> findPage(VarietyCriteria criteria) {
        StringBuilder jpql = new StringBuilder("SELECT v FROM Variety v");
        appendActiveClause(jpql, criteria);
        appendFilters(jpql, criteria);
        criteria.getLastIdFilter().ifPresent(value -> jpql.append(" AND v.id < :lastId"));
        jpql.append(" ORDER BY v.id DESC");

        TypedQuery<Variety> query = em.createQuery(jpql.toString(), Variety.class);
        bindFilters(query, criteria);
        criteria.getLastIdFilter().ifPresent(value -> query.setParameter("lastId", value));
        query.setMaxResults(VarietyCriteria.LENGTH + 1);
        return query.getResultList();
    }

    @Override
    public Long countActive(VarietyCriteria criteria) {
        StringBuilder jpql = new StringBuilder("SELECT COUNT(v) FROM Variety v");
        appendActiveClause(jpql, criteria);
        appendFilters(jpql, criteria);

        TypedQuery<Long> query = em.createQuery(jpql.toString(), Long.class);
        bindFilters(query, criteria);
        return query.getSingleResult();
    }

    @Override
    public Map<Long, Long> countBatchesByVarietyIds(List<Long> varietyIds) {
        Map<Long, Long> result = new HashMap<>();
        if (varietyIds == null || varietyIds.isEmpty()) {
            return result;
        }
        List<Object[]> rows = em.createQuery("""
                SELECT b.variety.id, COUNT(b) FROM Batch b
                WHERE b.variety.id IN :varietyIds
                  AND (b.isActive IS NULL OR b.isActive = true)
                GROUP BY b.variety.id
                """, Object[].class)
                .setParameter("varietyIds", varietyIds)
                .getResultList();
        for (Object[] row : rows) {
            result.put((Long) row[0], (Long) row[1]);
        }
        return result;
    }

    @Override
    public Variety findById(Long id) {
        return em.find(Variety.class, id);
    }

    @Override
    public boolean existsByCode(String code) {
        return existsByCodeAndIdNot(code, null);
    }

    @Override
    public boolean existsByCodeAndIdNot(String code, Long id) {
        if (code == null || code.isBlank()) {
            return false;
        }
        StringBuilder jpql = new StringBuilder("SELECT COUNT(v) FROM Variety v WHERE LOWER(v.code) = LOWER(:code)");
        if (id != null) {
            jpql.append(" AND v.id <> :id");
        }
        TypedQuery<Long> query = em.createQuery(jpql.toString(), Long.class);
        query.setParameter("code", code.trim());
        if (id != null) {
            query.setParameter("id", id);
        }
        return query.getSingleResult() > 0;
    }

    @Override
    public boolean existsByName(String name) {
        return existsByNameAndIdNot(name, null);
    }

    @Override
    public boolean existsByNameAndIdNot(String name, Long id) {
        StringBuilder jpql = new StringBuilder("SELECT COUNT(v) FROM Variety v WHERE LOWER(v.name) = LOWER(:name)");
        if (id != null) {
            jpql.append(" AND v.id <> :id");
        }
        TypedQuery<Long> query = em.createQuery(jpql.toString(), Long.class);
        query.setParameter("name", name);
        if (id != null) {
            query.setParameter("id", id);
        }
        return query.getSingleResult() > 0;
    }

    @Override
    public Long countBatches(Long varietyId) {
        TypedQuery<Long> query = em.createQuery(
                "SELECT COUNT(b) FROM Batch b WHERE b.variety.id = :varietyId AND (b.isActive IS NULL OR b.isActive = true)",
                Long.class);
        query.setParameter("varietyId", varietyId);
        return query.getSingleResult();
    }

    @Override
    public void delete(Variety variety) {
        em.remove(variety);
    }

    @Override
    public Variety save(Variety variety) {
        if (variety.getId() == null) {
            em.persist(variety);
            return variety;
        }
        return em.merge(variety);
    }
}
