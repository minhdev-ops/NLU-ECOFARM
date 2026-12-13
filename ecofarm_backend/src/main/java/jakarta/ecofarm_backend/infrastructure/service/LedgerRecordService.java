package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.LedgerRecord;

import java.util.List;
import java.util.Optional;

public interface LedgerRecordService {

    LedgerRecord persist(LedgerRecord record);

    LedgerRecord merge(LedgerRecord record);

    List<LedgerRecord> findByEventId(Long eventId);

    Optional<LedgerRecord> findByTransactionId(String transactionId);
}
