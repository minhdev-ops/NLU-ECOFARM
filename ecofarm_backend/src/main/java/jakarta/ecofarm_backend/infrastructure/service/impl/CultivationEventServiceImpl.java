package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.dto.request.EventPageCriteria;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.util.CanonicalJsonUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.CultivationEventRepository;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class CultivationEventServiceImpl implements CultivationEventService {

    private static final String GENESIS_PREV_HASH = "0x" + "0".repeat(64);

    @Inject
    private CultivationEventRepository cultivationEventRepository;

    @Override
    public List<CultivationEvent> findByBatchIdOrderBySeqAsc(Long batchId) {
        return cultivationEventRepository.findByBatchIdOrderBySeqAsc(batchId);
    }

    @Override
    public List<CultivationEvent> findUnanchoredByBatchIdOrderBySeqAsc(Long batchId) {
        return this.cultivationEventRepository.findUnanchoredByBatchIdOrderBySeqAsc(batchId);
    }

    @Override
    public List<Long> findBatchIdsWithUnanchoredEvents() {
        return this.cultivationEventRepository.findBatchIdsWithUnanchoredEvents();
    }

    @Override
    public Optional<CultivationEvent> findTopByBatchIdOrderBySeqDesc(Long batchId) {
        return this.cultivationEventRepository.findTopByBatchIdOrderBySeqDesc(batchId);
    }

    @Override
    public Optional<CultivationEvent> findById(Long id) {
        return cultivationEventRepository.findById(id);
    }

    @Override
    public Optional<CultivationEvent> findLatestAmendment(Long originalEventId) {
        return cultivationEventRepository.findLatestAmendment(originalEventId);
    }

    @Override
    public List<CultivationEvent> findPage(EventPageCriteria criteria) {
        return this.cultivationEventRepository.findPage(criteria);
    }

    @Override
    public List<CultivationEvent> findReviewPage(Long greenhouseId, EventPageCriteria criteria) {
        return this.cultivationEventRepository.findReviewPage(greenhouseId, criteria);
    }

    @Override
    public Long countReviewPage(Long greenhouseId, EventReviewStatus reviewStatus, Long excludeRecordedById) {
        return this.cultivationEventRepository.countReviewPage(greenhouseId, reviewStatus, excludeRecordedById);
    }

    @Override
    public Long countReviewPage(Long greenhouseId, EventReviewStatus reviewStatus, Long excludeRecordedById, Long ownerEngineerId) {
        return this.cultivationEventRepository.countReviewPage(greenhouseId, reviewStatus, excludeRecordedById, ownerEngineerId);
    }

    @Override
    public CultivationEvent save(CultivationEvent event) {
        if (event.getId() == null && (event.getPrevHash() == null || event.getPrevHash().isBlank())) {
            applyPrevHash(event);
        }
        return this.cultivationEventRepository.save(event);
    }

    private void applyPrevHash(CultivationEvent event) {
        if (event.getBatch() == null || event.getBatch().getId() == null) {
            event.setPrevHash(GENESIS_PREV_HASH);
            return;
        }
        String lastHash = this.cultivationEventRepository
                .findTopByBatchIdOrderBySeqDesc(event.getBatch().getId())
                .map(CultivationEvent::getEventData)
                .map(CanonicalJsonUtil::hashJson)
                .orElse(null);
        event.setPrevHash(lastHash != null ? lastHash : GENESIS_PREV_HASH);
    }
}
