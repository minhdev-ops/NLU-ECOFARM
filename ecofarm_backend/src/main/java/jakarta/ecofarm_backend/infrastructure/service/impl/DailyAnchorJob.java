package jakarta.ecofarm_backend.infrastructure.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.ecofarm_backend.common.util.BlockchainChainUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.CultivationEventRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.MerkleSnapshotRepository;
import jakarta.ecofarm_backend.infrastructure.service.AnchorService;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.DailyAnchorSummaryView;
import jakarta.ecofarm_backend.infrastructure.service.MerkleBatchingService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.inject.Inject;
import org.web3j.crypto.Hash;

import java.util.ArrayList;
import java.util.List;

@Singleton
public class DailyAnchorJob {

    @Inject
    private BatchService batchService;

    @Inject
    private MerkleBatchingService merkleBatchingService;

    @Inject
    private MerkleSnapshotRepository merkleSnapshotRepository;

    @Inject
    private OutboxEventService outboxEventService;

    @Inject
    private CultivationEventService cultivationEventService;

    @Inject
    private CultivationEventRepository cultivationEventRepository;

    @Inject
    private AnchorService anchorService;

    @Inject
    private BlockchainConfig blockchainConfig;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Schedule(second = "0", minute = "0", hour = "2", persistent = false, info = "DailyAnchorJob")
    public void execute() {
        runDailyAnchor();
    }

    public DailyAnchorSummaryView runDailyAnchor() {
        List<Long> snapshotIds = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        int batchesScanned = 0;
        int batchesAnchored = 0;
        int totalEventsAnchored = 0;

        try {
            List<Long> batchIds = cultivationEventRepository.findBatchIdsWithUnanchoredEvents();
            batchesScanned = batchIds != null ? batchIds.size() : 0;
            if (batchIds != null) {
                for (Long batchId : batchIds) {
                    BatchAnchorOutcome outcome = processBatch(batchId, errors);
                    if (outcome != null) {
                        batchesAnchored++;
                        totalEventsAnchored += outcome.eventCount();
                        if (outcome.snapshotId() != null) {
                            snapshotIds.add(outcome.snapshotId());
                        }
                    }
                }
            }
        } catch (Exception e) {
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getName();
            errors.add(msg);
            System.err.println("Error in DailyAnchorJob: " + msg);
        }

        return new DailyAnchorSummaryView(batchesScanned, batchesAnchored, totalEventsAnchored, snapshotIds, errors);
    }

    private record BatchAnchorOutcome(Long snapshotId, int eventCount) {}

    private BatchAnchorOutcome processBatch(Long batchId, List<String> errors) {
        try {
            Batch batch = batchService.findById(batchId);
            if (batch == null) {
                return null;
            }
            List<CultivationEvent> unanchoredEvents = cultivationEventService.findUnanchoredByBatchIdOrderBySeqAsc(batchId);
            if (unanchoredEvents == null || unanchoredEvents.isEmpty()) {
                return null;
            }
            String batchKey = (batch.getBatchCode() != null && !batch.getBatchCode().isBlank())
                    ? batch.getBatchCode() : String.valueOf(batchId);
            String batchIdHash = Hash.sha3String(batchKey);
            int fromSeq = unanchoredEvents.get(0).getSeq();
            int toSeq = unanchoredEvents.get(unanchoredEvents.size() - 1).getSeq();

            if (outboxEventService.existsPendingByBatchIdHashAndRange(batchIdHash, fromSeq, toSeq, OutboxTarget.PUBLIC)) {
                return null;
            }

            boolean alreadyAnchoredOnPublic = hasExistingPublicAnchor(batchId);

            long now = System.currentTimeMillis();
            MerkleBatchingService.BatchResult batchResult = merkleBatchingService.buildBatch(unanchoredEvents, batchKey);

            List<List<String>> proofs = batchResult.proofs();
            for (int i = 0; i < unanchoredEvents.size(); i++) {
                CultivationEvent event = unanchoredEvents.get(i);
                if (i < proofs.size()) {
                    event.setMerkleProof(MAPPER.writeValueAsString(proofs.get(i)));
                }
                cultivationEventRepository.save(event);
            }

            ObjectNode metadataNode = MAPPER.createObjectNode();
            metadataNode.put("fromSeq", batchResult.fromSeq());
            metadataNode.put("toSeq", batchResult.toSeq());
            metadataNode.put("count", batchResult.count());
            metadataNode.put("batchIdHash", batchIdHash);
            metadataNode.set("proofs", MAPPER.valueToTree(batchResult.proofs()));

            MerkleSnapshot newSnapshot = MerkleSnapshot.builder()
                    .batch(batch)
                    .rootHash(batchResult.merkleRoot())
                    .snapshotAt(now)
                    .eventCount(batchResult.count())
                    .metadata(metadataNode.toString())
                    .build();
            merkleSnapshotRepository.persist(newSnapshot);

            if (anchorService != null) {
                Anchor pendingAnchor = Anchor.builder()
                        .snapshot(newSnapshot)
                        .chainName(BlockchainChainUtil.publicChainName(blockchainConfig))
                        .status(AnchorStatus.PENDING)
                        .build();
                anchorService.persist(pendingAnchor);
            }

            ObjectNode payload = MAPPER.createObjectNode();
            payload.put("action", "DAILY_MERKLE_ANCHOR");
            payload.put("batchId", batchIdHash);
            payload.put("batchNumericId", batch.getId());
            payload.put("batchCode", batchKey);
            payload.put("root", batchResult.merkleRoot());
            payload.put("rootHash", batchResult.merkleRoot());
            payload.put("merkleRoot", batchResult.merkleRoot());
            payload.put("fromSeq", batchResult.fromSeq());
            payload.put("toSeq", batchResult.toSeq());
            payload.put("count", batchResult.count());
            payload.put("eventCount", batchResult.count());
            payload.put("update", alreadyAnchoredOnPublic);
            if (newSnapshot.getId() != null) {
                payload.put("snapshotId", newSnapshot.getId());
            }

            OutboxEvent outboxEvent = OutboxEvent.builder()
                    .batchIdHash(batchIdHash)
                    .seq(outboxEventService.findNextSeqByBatchIdHash(batchIdHash))
                    .targetChain(OutboxTarget.PUBLIC)
                    .payload(payload.toString())
                    .status(OutboxEvent.OutboxStatus.PENDING)
                    .retryCount(0)
                    .build();
            outboxEventService.persist(outboxEvent);

            return new BatchAnchorOutcome(newSnapshot.getId(), batchResult.count());
        } catch (Exception e) {
            String msg = "Batch " + batchId + ": " + (e.getMessage() != null ? e.getMessage() : e.getClass().getName());
            errors.add(msg);
            System.err.println("Error processing batch " + batchId + ": " + e.getMessage());
            return null;
        }
    }

    private boolean hasExistingPublicAnchor(Long batchId) {
        if (anchorService == null || merkleSnapshotRepository == null) {
            return false;
        }
        try {
            MerkleSnapshot previous = merkleSnapshotRepository.findByBatchId(batchId);
            if (previous == null || previous.getId() == null) {
                return false;
            }
            return anchorService.findBySnapshotId(previous.getId()).stream()
                    .anyMatch(a -> BlockchainChainUtil.isPublicChainName(a.getChainName(), blockchainConfig)
                            && (a.getStatus() == AnchorStatus.SUBMITTED || a.getStatus() == AnchorStatus.CONFIRMED));
        } catch (Exception e) {
            return false;
        }
    }
}
