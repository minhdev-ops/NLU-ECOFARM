package jakarta.ecofarm_backend.infrastructure.persistence.repository.impl;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.MerkleSnapshotRepository;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;

import java.util.List;
import java.util.Optional;

@Stateless
public class MerkleSnapshotRepositoryImpl implements MerkleSnapshotRepository {

    @PersistenceContext
    private EntityManager em;

    @Override
    public void persist(MerkleSnapshot snapshot) {
        em.persist(snapshot);
    }

    @Override
    public MerkleSnapshot findById(Long id) {
        return em.find(MerkleSnapshot.class, id);
    }

    @Override
    public List<MerkleSnapshot> findAll() {

        TypedQuery<MerkleSnapshot> q = em.createQuery(
                "select distinct s from MerkleSnapshot s left join fetch s.batch",
                MerkleSnapshot.class);
        return q.getResultList();
    }

    @Override
    public Optional<MerkleSnapshot> findLatestByBatchId(Long batchId) {
        MerkleSnapshot snapshot = findByBatchId(batchId);
        return snapshot != null ? Optional.of(snapshot) : Optional.empty();
    }

    @Override
    public MerkleSnapshot findByBatchId(Long batchId) {
        TypedQuery<MerkleSnapshot> q = em.createQuery(
            "select s from MerkleSnapshot s where s.batch.id = :batchId order by s.id desc",
            MerkleSnapshot.class);
        q.setParameter("batchId", batchId);
        List<MerkleSnapshot> results = q.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

    @Override
    public MerkleSnapshot findByBatchIdAndMerkleRoot(Long batchId, String merkleRoot) {
        if (merkleRoot == null || merkleRoot.isBlank()) {
            return null;
        }
        TypedQuery<MerkleSnapshot> q = em.createQuery(
            "select s from MerkleSnapshot s where s.batch.id = :batchId "
                    + "and lower(s.rootHash) = lower(:merkleRoot) order by s.id desc",
            MerkleSnapshot.class);
        q.setParameter("batchId", batchId);
        q.setParameter("merkleRoot", merkleRoot);
        List<MerkleSnapshot> results = q.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

}
