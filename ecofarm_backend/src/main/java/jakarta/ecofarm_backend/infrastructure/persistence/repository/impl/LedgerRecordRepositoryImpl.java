package jakarta.ecofarm_backend.infrastructure.persistence.repository.impl;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.LedgerRecord;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.LedgerRecordRepository;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.List;
import java.util.Optional;

@Stateless
public class LedgerRecordRepositoryImpl implements LedgerRecordRepository {

    @PersistenceContext
    private EntityManager em;

    @Override
    public LedgerRecord persist(LedgerRecord record) {
        em.persist(record);
        return record;
    }

    @Override
    public LedgerRecord merge(LedgerRecord record) {
        return em.merge(record);
    }

    @Override
    public List<LedgerRecord> findByEventId(Long eventId) {
        return em.createQuery(
                        "select l from LedgerRecord l where l.event.id = :eventId order by l.id desc",
                        LedgerRecord.class)
                .setParameter("eventId", eventId)
                .getResultList();
    }

    @Override
    public Optional<LedgerRecord> findByTransactionId(String transactionId) {
        if (transactionId == null || transactionId.isBlank()) {
            return Optional.empty();
        }
        return em.createQuery(
                        "select l from LedgerRecord l where l.transactionId = :txId order by l.id desc",
                        LedgerRecord.class)
                .setParameter("txId", transactionId)
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
    }
}
