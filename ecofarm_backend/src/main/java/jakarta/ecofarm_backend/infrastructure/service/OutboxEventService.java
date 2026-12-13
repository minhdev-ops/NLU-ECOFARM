package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;

import java.util.List;
import java.util.Optional;

public interface OutboxEventService {

    void persist(OutboxEvent event);

    OutboxEvent findById(Long id);

    List<OutboxEvent> findPending();

    void incrementAttempts(OutboxEvent event);

    void complete(OutboxEvent event);

    void markFailed(OutboxEvent event, String errorMsg);

    boolean existsProcessedByBatchIdHashAndSeq(String batchIdHash, int seq);

    boolean existsPendingByBatchIdHashAndRange(String batchIdHash, int fromSeq, int toSeq, OutboxTarget targetChain);

    int findNextSeqByBatchIdHash(String batchIdHash);

    int requeueFailed();

    OutboxEvent createTestOutbox(String data);

    Optional<OutboxEvent> findLatestProcessedByBatchIdHash(String batchIdHash);
}
