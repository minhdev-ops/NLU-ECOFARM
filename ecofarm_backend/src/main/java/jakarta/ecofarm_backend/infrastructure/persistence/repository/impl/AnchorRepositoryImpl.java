package jakarta.ecofarm_backend.infrastructure.persistence.repository.impl;

import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.AnchorRepository;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.util.List;
import java.util.Optional;

@Stateless
public class AnchorRepositoryImpl implements AnchorRepository {

    @PersistenceContext
    private EntityManager em;

    @Override
    public void persist(Anchor anchor) {
        em.persist(anchor);
    }

    @Override
    public Anchor merge(Anchor anchor) {
        return em.merge(anchor);
    }

    @Override
    public Anchor findById(Long id) {
        return em.find(Anchor.class, id);
    }

    @Override
    public List<Anchor> findByStatus(AnchorStatus status) {
        TypedQuery<Anchor> q = em.createQuery("select a from Anchor a where a.status = :status", Anchor.class);
        q.setParameter("status", status);
        return q.getResultList();
    }

    @Override
    public List<Anchor> findPage(int page, int size) {
        return em.createQuery("select a from Anchor a order by a.id desc", Anchor.class)
                .setFirstResult(page * size)
                .setMaxResults(size)
                .getResultList();
    }

    @Override
    public long count() {
        return em.createQuery("select count(a) from Anchor a", Long.class)
                .getSingleResult();
    }

    @Override
    public List<Anchor> findBySnapshotId(Long snapshotId) {
        TypedQuery<Anchor> q = em.createQuery(
                "select a from Anchor a where a.snapshot.id = :snapshotId",
                Anchor.class);
        q.setParameter("snapshotId", snapshotId);
        return q.getResultList();
    }

    @Override
    public Optional<Anchor> findLatestByChainName(String chainName) {
        TypedQuery<Anchor> q = em.createQuery(
                "select a from Anchor a where a.chainName = :chainName order by a.id desc",
                Anchor.class);
        q.setParameter("chainName", chainName);
        q.setMaxResults(1);
        List<Anchor> result = q.getResultList();
        return result.isEmpty() ? Optional.empty() : Optional.of(result.get(0));
    }
}
