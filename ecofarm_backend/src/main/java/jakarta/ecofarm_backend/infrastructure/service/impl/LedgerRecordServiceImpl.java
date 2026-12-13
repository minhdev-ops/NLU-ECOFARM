package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.LedgerRecord;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.LedgerRecordRepository;
import jakarta.ecofarm_backend.infrastructure.service.LedgerRecordService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class LedgerRecordServiceImpl implements LedgerRecordService {

    @Inject
    private LedgerRecordRepository ledgerRecordRepository;

    @Override
    public LedgerRecord persist(LedgerRecord record) {
        return ledgerRecordRepository.persist(record);
    }

    @Override
    public LedgerRecord merge(LedgerRecord record) {
        return ledgerRecordRepository.merge(record);
    }

    @Override
    public List<LedgerRecord> findByEventId(Long eventId) {
        return ledgerRecordRepository.findByEventId(eventId);
    }

    @Override
    public Optional<LedgerRecord> findByTransactionId(String transactionId) {
        return ledgerRecordRepository.findByTransactionId(transactionId);
    }
}
