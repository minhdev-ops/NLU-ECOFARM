package jakarta.ecofarm_backend.infrastructure.persistence.repository.impl;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.Fruit;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.FruitRepository;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.List;

@Stateless
public class FruitRepositoryImpl implements FruitRepository {

    private static final int BATCH_SIZE = 500;

    @PersistenceContext
    private EntityManager em;

    @Override
    public void persist(Fruit fruit) {
        em.persist(fruit);
    }

    @Override
    public void persistAll(List<Fruit> fruits) {
        if (fruits == null || fruits.isEmpty()) {
            return;
        }
        for (int i = 0; i < fruits.size(); i++) {
            em.persist(fruits.get(i));
            if ((i + 1) % BATCH_SIZE == 0) {
                em.flush();
                for (int j = i - BATCH_SIZE + 1; j <= i; j++) {
                    em.detach(fruits.get(j));
                }
            }
        }
        em.flush();
    }

    @Override
    public List<Fruit> findByQrCodeIdOrderBySerialNoAsc(Long qrCodeId) {
        return em.createQuery(
                        "select f from Fruit f where f.qrCode.id = :qrCodeId and (f.isActive is null or f.isActive = true) order by f.serialNo asc",
                        Fruit.class)
                .setParameter("qrCodeId", qrCodeId)
                .getResultList();
    }

    @Override
    public List<Fruit> findPageByQrCodeId(Long qrCodeId, int offset, int limit) {
        return em.createQuery(
                        "select f from Fruit f where f.qrCode.id = :qrCodeId and (f.isActive is null or f.isActive = true) order by f.serialNo asc",
                        Fruit.class)
                .setParameter("qrCodeId", qrCodeId)
                .setFirstResult(offset)
                .setMaxResults(limit)
                .getResultList();
    }

    @Override
    public long countByQrCodeId(Long qrCodeId) {
        Long cnt = em.createQuery(
                        "select count(f) from Fruit f where f.qrCode.id = :qrCodeId and (f.isActive is null or f.isActive = true)",
                        Long.class)
                .setParameter("qrCodeId", qrCodeId)
                .getSingleResult();
        return cnt != null ? cnt : 0L;
    }
}
