package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.OutboxEventRepository;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class OutboxEventServiceImpl implements OutboxEventService {

    @Inject
    private OutboxEventRepository outboxEventRepository;

    @Override
    public void persist(OutboxEvent event) {
        this.outboxEventRepository.persist(event);
    }

    @Override
    public OutboxEvent findById(Long id) {
        return this.outboxEventRepository.findById(id);
    }

    @Override
    public List<OutboxEvent> findPending() {
        return this.outboxEventRepository.findPending();
    }

    @Override
    public void incrementAttempts(OutboxEvent event) {
        this.outboxEventRepository.incrementAttempts(event);
    }

    @Override
    public void complete(OutboxEvent event) {
        this.outboxEventRepository.complete(event);
    }

    @Override
    public void markFailed(OutboxEvent event, String errorMsg) {
        this.outboxEventRepository.markFailed(event, errorMsg);
    }

    @Override
    public boolean existsProcessedByBatchIdHashAndSeq(String batchIdHash, int seq) {
        return this.outboxEventRepository.existsProcessedByBatchIdHashAndSeq(batchIdHash, seq);
    }

    @Override
    public boolean existsPendingByBatchIdHashAndRange(String batchIdHash, int fromSeq, int toSeq, OutboxTarget targetChain) {
        return this.outboxEventRepository.existsPendingByBatchIdHashAndRange(batchIdHash, fromSeq, toSeq, targetChain);
    }

    @Override
    public int findNextSeqByBatchIdHash(String batchIdHash) {
        return this.outboxEventRepository.findNextSeqByBatchIdHash(batchIdHash);
    }

    @Override
    public int requeueFailed() {
        return this.outboxEventRepository.requeueFailed();
    }

    @Override
    public OutboxEvent createTestOutbox(String data) {
        OutboxEvent event = OutboxEvent.builder()
                .batchIdHash("0x" + Long.toHexString(System.currentTimeMillis()))
                .seq(1)
                .targetChain(OutboxTarget.BOTH)
                .payload(data)
                .status(OutboxEvent.OutboxStatus.PENDING)
                .retryCount(0)
                .build();
        this.outboxEventRepository.persist(event);
        return event;
    }

    @Override
    public Optional<OutboxEvent> findLatestProcessedByBatchIdHash(String batchIdHash) {
        return this.outboxEventRepository.findLatestProcessedByBatchIdHash(batchIdHash);
    }
}
