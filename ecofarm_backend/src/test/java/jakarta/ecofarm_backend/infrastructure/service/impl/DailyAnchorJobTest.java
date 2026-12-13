package jakarta.ecofarm_backend.infrastructure.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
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
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.web3j.crypto.Hash;

import java.util.ArrayList;
import java.util.List;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class DailyAnchorJobTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private DailyAnchorJob job;
    private List<CultivationEvent> savedEvents;
    private List<MerkleSnapshot> persistedSnapshots;
    private List<Anchor> persistedAnchors;
    private List<OutboxEvent> persistedOutbox;
    private boolean hasPendingPublicOutbox;
    private MerkleSnapshot existingSnapshot;
    private List<Anchor> existingAnchors;

    @BeforeEach
    void setUp() {
        job = new DailyAnchorJob();
        savedEvents = new ArrayList<>();
        persistedSnapshots = new ArrayList<>();
        persistedAnchors = new ArrayList<>();
        persistedOutbox = new ArrayList<>();
        hasPendingPublicOutbox = false;
        existingSnapshot = null;
        existingAnchors = List.of();

        Batch batch = Batch.builder().id(10L).batchCode("DL-GH1-121226").build();
        List<CultivationEvent> events = List.of(
                CultivationEvent.builder().id(1L).batch(batch).seq(1).eventType(EventType.SOWING)
                        .status(EventChainStatus.CONFIRMED).reviewStatus(EventReviewStatus.APPROVED)
                        .eventData("{\"step\":1}").prevHash("0x" + "0".repeat(64)).build(),
                CultivationEvent.builder().id(2L).batch(batch).seq(2).eventType(EventType.FERTILIZE_IRRIGATE)
                        .status(EventChainStatus.CONFIRMED).reviewStatus(EventReviewStatus.APPROVED)
                        .eventData("{\"step\":2}").prevHash("0x" + "1".repeat(64)).build()
        );

        inject(job, "batchService", proxy(BatchService.class, (p, m, a) ->
                "findById".equals(m.getName()) ? batch : null));
        inject(job, "merkleBatchingService", new MerkleBatchingServiceImpl());
        inject(job, "blockchainConfig", new BlockchainConfig());
        inject(job, "cultivationEventRepository", proxy(CultivationEventRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findBatchIdsWithUnanchoredEvents" -> List.of(10L);
            case "save" -> {
                savedEvents.add((CultivationEvent) a[0]);
                yield a[0];
            }
            default -> null;
        }));
        inject(job, "cultivationEventService", proxy(CultivationEventService.class, (p, m, a) ->
                "findUnanchoredByBatchIdOrderBySeqAsc".equals(m.getName()) ? events : null));
        inject(job, "merkleSnapshotRepository", proxy(MerkleSnapshotRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByBatchId" -> existingSnapshot;
            case "persist" -> {
                MerkleSnapshot snap = (MerkleSnapshot) a[0];
                inject(snap, "id", 500L + persistedSnapshots.size());
                persistedSnapshots.add(snap);
                yield null;
            }
            default -> null;
        }));
        inject(job, "anchorService", proxy(AnchorService.class, (p, m, a) -> switch (m.getName()) {
            case "findBySnapshotId" -> existingAnchors;
            case "persist" -> {
                persistedAnchors.add((Anchor) a[0]);
                yield null;
            }
            default -> null;
        }));
        inject(job, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) -> switch (m.getName()) {
            case "existsPendingByBatchIdHashAndRange" -> hasPendingPublicOutbox;
            case "findNextSeqByBatchIdHash" -> 3;
            case "persist" -> {
                persistedOutbox.add((OutboxEvent) a[0]);
                yield null;
            }
            default -> null;
        }));
    }

    @Test
    void runDailyAnchorSavesProofsSnapshotPendingAnchorAndPolygonOutbox() throws Exception {
        DailyAnchorSummaryView summary = job.runDailyAnchor();

        assertEquals(1, summary.batchesScanned());
        assertEquals(1, summary.batchesAnchored());
        assertEquals(2, summary.totalEventsAnchored());
        assertEquals(List.of(500L), summary.snapshotIds());
        assertTrue(summary.errors().isEmpty());

        assertEquals(2, savedEvents.size());
        for (CultivationEvent ev : savedEvents) {
            assertNotNull(ev.getMerkleProof());
            assertTrue(ev.getMerkleProof().startsWith("["));
        }

        assertEquals(1, persistedSnapshots.size());
        MerkleSnapshot snap = persistedSnapshots.get(0);
        assertEquals(2, snap.getEventCount());

        assertEquals(1, persistedAnchors.size());
        Anchor anchor = persistedAnchors.get(0);
        assertEquals(AnchorStatus.PENDING, anchor.getStatus());
        assertEquals(BlockchainChainUtil.PUBLIC_CHAIN, anchor.getChainName());

        assertEquals(1, persistedOutbox.size());
        OutboxEvent outbox = persistedOutbox.get(0);
        assertEquals(OutboxTarget.PUBLIC, outbox.getTargetChain());
        JsonNode payload = MAPPER.readTree(outbox.getPayload());
        assertEquals(Hash.sha3String("DL-GH1-121226"), payload.get("batchId").asText());
        assertEquals(snap.getRootHash(), payload.get("root").asText());
        assertEquals(1, payload.get("fromSeq").asInt());
        assertEquals(2, payload.get("toSeq").asInt());
        assertEquals(2, payload.get("count").asInt());
        assertFalse(payload.get("update").asBoolean());
        assertEquals(500L, payload.get("snapshotId").asLong());
    }

    @Test
    void setsUpdateTrueWhenBatchAlreadyHasPublicAnchor() throws Exception {
        existingSnapshot = MerkleSnapshot.builder().id(400L).build();
        Anchor confirmedPublic = Anchor.builder().id(9L).chainName(BlockchainChainUtil.PUBLIC_CHAIN)
                .status(AnchorStatus.CONFIRMED).build();
        existingAnchors = List.of(confirmedPublic);

        job.runDailyAnchor();

        assertEquals(1, persistedOutbox.size());
        JsonNode payload = MAPPER.readTree(persistedOutbox.get(0).getPayload());
        assertTrue(payload.get("update").asBoolean());
    }

    @Test
    void skipsBatchWhenPublicOutboxAlreadyPending() {
        hasPendingPublicOutbox = true;

        DailyAnchorSummaryView summary = job.runDailyAnchor();

        assertEquals(1, summary.batchesScanned());
        assertEquals(0, summary.batchesAnchored());
        assertTrue(persistedSnapshots.isEmpty());
        assertTrue(persistedOutbox.isEmpty());
    }
}
