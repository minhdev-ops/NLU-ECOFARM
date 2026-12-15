package jakarta.ecofarm_backend.infrastructure.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.ecofarm_backend.common.util.BlockchainChainUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.PolygonClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.LedgerRecord;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.BatchRepository;
import jakarta.ecofarm_backend.infrastructure.service.AnchorService;
import jakarta.ecofarm_backend.infrastructure.service.AuditLogService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.LedgerRecordService;
import jakarta.ecofarm_backend.infrastructure.service.MerkleSnapshotService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.invokePrivate;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class BlockchainAnchoringServiceImplTest {

    private final BlockchainAnchoringServiceImpl service = new BlockchainAnchoringServiceImpl();

    @Test
    void parsePayloadFailsSoftOnNullOrMalformedJson() {
        assertNull(invokePrivate(service, "parsePayload", (String) null));
        assertNull(invokePrivate(service, "parsePayload", ""));
        assertNull(invokePrivate(service, "parsePayload", "   "));
        assertNull(invokePrivate(service, "parsePayload", "not-json"));

        JsonNode parsed = invokePrivate(service, "parsePayload", "{\"batchId\":7,\"snapshotId\":3}");
        assertNotNull(parsed);
        assertEquals(7, parsed.get("batchId").asLong());
        assertEquals(3, parsed.get("snapshotId").asLong());
    }

    @Test
    void handleFailureDeadLettersAfterFiveAttempts() {
        List<String> calls = new ArrayList<>();
        OutboxEventService outbox = proxy(OutboxEventService.class, (p, m, a) -> {
            calls.add(m.getName());
            return null;
        });
        inject(service, "outboxEventService", outbox);
        inject(service, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));

        OutboxEvent retry = OutboxEvent.builder().id(1L).batchIdHash("h").seq(1).retryCount(3).build();
        invokePrivate(service, "handleFailure", retry, new RuntimeException("boom"));
        assertTrue(calls.contains("incrementAttempts"), "retryCount+1=4 < 5 should retry");

        calls.clear();
        OutboxEvent dead = OutboxEvent.builder().id(2L).batchIdHash("h").seq(2).retryCount(4).build();
        invokePrivate(service, "handleFailure", dead, new RuntimeException("boom"));
        assertTrue(calls.contains("markFailed"), "retryCount+1=5 should go to DLQ");
    }

    @Test
    void upsertAnchorReusesExistingAnchorForSameChain() {
        MerkleSnapshot snapshot = MerkleSnapshot.builder().id(11L).rootHash("0xROOT").build();
        Anchor existing = new Anchor();
        inject(existing, "id", 100L);
        existing.setChainName(BlockchainChainUtil.PRIVATE_CHAIN);

        AnchorService anchors = proxy(AnchorService.class, (p, m, a) -> {
            if ("findBySnapshotId".equals(m.getName())) return List.of(existing);
            if ("merge".equals(m.getName())) return a[0];
            return null;
        });
        inject(service, "anchorService", anchors);

        invokePrivate(service, "upsertAnchor", snapshot, BlockchainChainUtil.PRIVATE_CHAIN, "0xTX", 50L);

        assertEquals(100L, existing.getId(), "retry should update the existing anchor, not create a duplicate");
        assertEquals("SUBMITTED", existing.getStatus() != null ? existing.getStatus().name() : null);
        assertEquals("0xTX", existing.getBlockchainTxHash());
        assertEquals(50L, existing.getBlockNumber());
    }

    @Test
    void upsertAnchorCreatesFreshAnchorWhenNoneExists() {
        MerkleSnapshot snapshot = MerkleSnapshot.builder().id(12L).rootHash("0xROOT").build();
        AtomicReference<Anchor> merged = new AtomicReference<>();
        AnchorService anchors = proxy(AnchorService.class, (p, m, a) -> {
            if ("findBySnapshotId".equals(m.getName())) return List.of();
            if ("merge".equals(m.getName())) { merged.set((Anchor) a[0]); return a[0]; }
            return null;
        });
        inject(service, "anchorService", anchors);

        invokePrivate(service, "upsertAnchor", snapshot, BlockchainChainUtil.PUBLIC_CHAIN, "0xPUBLIC", 99L);

        assertNotNull(merged.get());
        assertNull(merged.get().getId(), "brand-new anchor has no id yet");
        assertEquals(BlockchainChainUtil.PUBLIC_CHAIN, merged.get().getChainName());
        assertEquals("0xPUBLIC", merged.get().getBlockchainTxHash());
        assertEquals("SUBMITTED", merged.get().getStatus() != null ? merged.get().getStatus().name() : null);
    }

    @Test
    void markBatchActiveIsIdempotentAndOnlyTouchesAnchoringBatches() {
        MerkleSnapshot snapshot = MerkleSnapshot.builder().id(21L).build();
        Anchor anchor = new Anchor();
        anchor.setSnapshot(snapshot);

        Batch anchoring = Batch.builder().id(1L).status(BatchStatus.ANCHORING).build();
        inject(service, "batchRepository", proxy(BatchRepository.class, (p, m, a) -> {
            if ("findBySnapshotId".equals(m.getName())) return anchoring;
            return null;
        }));
        invokePrivate(service, "markBatchActive", anchor);
        assertEquals("ACTIVE", anchoring.getStatus() != null ? anchoring.getStatus().name() : null);

        Batch active = Batch.builder().id(2L).status(BatchStatus.ACTIVE).build();
        inject(service, "batchRepository", proxy(BatchRepository.class, (p, m, a) -> {
            if ("findBySnapshotId".equals(m.getName())) return active;
            return null;
        }));
        invokePrivate(service, "markBatchActive", anchor);
        assertEquals("ACTIVE", active.getStatus() != null ? active.getStatus().name() : null, "idempotent: already-active batch unchanged");

        Anchor noSnapshot = new Anchor();
        assertDoesNotThrow(() -> invokePrivate(service, "markBatchActive", noSnapshot));
    }

    @Test
    void privateTargetRoutesToBesuOnlyAndRecordsLedgerAndConfirmsEvent() {
        AtomicInteger besuCalls = new AtomicInteger();
        AtomicInteger polygonCalls = new AtomicInteger();
        AtomicReference<LedgerRecord> savedLedger = new AtomicReference<>();
        AtomicReference<OutboxEvent> completed = new AtomicReference<>();

        CultivationEvent ce = CultivationEvent.builder()
                .id(55L).seq(1).status(EventChainStatus.PENDING).eventData("{\"v\":1}").build();

        inject(service, "config", new BlockchainConfig());
        inject(service, "besuClient", new BesuClient() {
            @Override
            public String sendTransaction(String data) {
                besuCalls.incrementAndGet();
                return "0xBESU_TX";
            }

            @Override
            public long getCurrentBlockNumber() {
                return 101L;
            }
        });
        inject(service, "polygonClient", new PolygonClient() {
            @Override
            public String sendTransaction(String data) {
                polygonCalls.incrementAndGet();
                return "0xPOLY_TX";
            }
        });
        inject(service, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) -> switch (m.getName()) {
            case "existsProcessedByBatchIdHashAndSeq" -> false;
            case "complete" -> { completed.set((OutboxEvent) a[0]); yield null; }
            default -> null;
        }));
        inject(service, "cultivationEventService", proxy(CultivationEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> Optional.of(ce);
            case "save" -> a[0];
            default -> null;
        }));
        inject(service, "ledgerRecordService", proxy(LedgerRecordService.class, (p, m, a) -> {
            if ("persist".equals(m.getName())) {
                savedLedger.set((LedgerRecord) a[0]);
                return a[0];
            }
            return null;
        }));
        inject(service, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));

        String payload = "{\"batchId\":\"" + "0x" + "11".repeat(32) + "\",\"eventId\":55,\"eventHash\":\""
                + "0x" + "22".repeat(32) + "\",\"prevHash\":\"" + "0x" + "00".repeat(32) + "\"}";
        OutboxEvent outbox = OutboxEvent.builder()
                .id(10L).batchIdHash("0x" + "11".repeat(32)).seq(1)
                .targetChain(OutboxTarget.PRIVATE).payload(payload).retryCount(0).build();

        invokePrivate(service, "processSingleEvent", outbox);

        assertEquals(1, besuCalls.get());
        assertEquals(0, polygonCalls.get());
        assertSame(outbox, completed.get());
        assertEquals(EventChainStatus.CONFIRMED, ce.getStatus());
        assertNotNull(savedLedger.get());
        assertEquals("0xBESU_TX", savedLedger.get().getTransactionId());
        assertEquals(101L, savedLedger.get().getBlockNumber());
    }

    @Test
    void publicTargetRoutesToPolygonOnly() {
        AtomicInteger besuCalls = new AtomicInteger();
        AtomicInteger polygonCalls = new AtomicInteger();
        List<Anchor> mergedAnchors = new ArrayList<>();

        BlockchainConfig cfg = new BlockchainConfig();
        cfg.setPublicRpcEndpoint("https://rpc.example");
        MerkleSnapshot snapshot = MerkleSnapshot.builder().id(88L).rootHash("0x" + "ab".repeat(32)).eventCount(4).build();

        inject(service, "config", cfg);
        inject(service, "besuClient", new BesuClient() {
            @Override
            public String sendTransaction(String data) {
                besuCalls.incrementAndGet();
                return "0xBESU";
            }
        });
        inject(service, "polygonClient", new PolygonClient() {
            @Override
            public String sendTransaction(String data) {
                polygonCalls.incrementAndGet();
                return "0xPOLY";
            }

            @Override
            public long getCurrentBlockNumber() {
                return 222L;
            }
        });
        inject(service, "merkleSnapshotService", proxy(MerkleSnapshotService.class, (p, m, a) ->
                "findById".equals(m.getName()) ? snapshot : null));
        inject(service, "anchorService", proxy(AnchorService.class, (p, m, a) -> switch (m.getName()) {
            case "findBySnapshotId" -> List.of();
            case "merge" -> { mergedAnchors.add((Anchor) a[0]); yield a[0]; }
            default -> null;
        }));
        inject(service, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) ->
                "existsProcessedByBatchIdHashAndSeq".equals(m.getName()) ? false : null));
        inject(service, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));

        String payload = "{\"batchId\":\"" + "0x" + "11".repeat(32) + "\",\"root\":\""
                + "0x" + "ab".repeat(32) + "\",\"fromSeq\":1,\"toSeq\":4,\"count\":4,\"snapshotId\":88}";
        OutboxEvent outbox = OutboxEvent.builder()
                .id(11L).batchIdHash("0x" + "11".repeat(32)).seq(2)
                .targetChain(OutboxTarget.PUBLIC).payload(payload).retryCount(0).build();

        invokePrivate(service, "processSingleEvent", outbox);

        assertEquals(0, besuCalls.get());
        assertEquals(1, polygonCalls.get());
        assertEquals(1, mergedAnchors.size());
        assertEquals(BlockchainChainUtil.PUBLIC_CHAIN, mergedAnchors.get(0).getChainName());
        assertEquals("0xPOLY", mergedAnchors.get(0).getBlockchainTxHash());
        assertEquals(AnchorStatus.SUBMITTED, mergedAnchors.get(0).getStatus());
    }

    @Test
    void checkConfirmationsUsesChainThresholdsAndMarksRevertedAsFailed() {
        BlockchainConfig cfg = new BlockchainConfig();
        cfg.setPrivateRequiredConfirmations(1);
        cfg.setRequiredConfirmations(12);

        MerkleSnapshot snap = MerkleSnapshot.builder().id(5L).build();
        Anchor besuAnchor = Anchor.builder().id(1L).snapshot(snap)
                .chainName(BlockchainChainUtil.PRIVATE_CHAIN).blockchainTxHash("0xBESU")
                .status(AnchorStatus.SUBMITTED).blockNumber(10L).build();
        Anchor polyAnchor = Anchor.builder().id(2L).snapshot(snap)
                .chainName(BlockchainChainUtil.PUBLIC_CHAIN).blockchainTxHash("0xPOLY")
                .status(AnchorStatus.SUBMITTED).blockNumber(20L).build();

        Batch batch = Batch.builder().id(9L).status(BatchStatus.ANCHORING).build();
        inject(service, "config", cfg);
        inject(service, "besuClient", new BesuClient() {
            @Override
            public int getConfirmations(String txHash) {
                return 1;
            }
        });
        inject(service, "polygonClient", new PolygonClient() {
            @Override
            public int getConfirmations(String txHash) {
                return -1;
            }
        });
        inject(service, "anchorService", proxy(AnchorService.class, (p, m, a) -> switch (m.getName()) {
            case "findByStatus" -> List.of(besuAnchor, polyAnchor);
            case "findBySnapshotId" -> List.of(besuAnchor, polyAnchor);
            case "merge" -> a[0];
            default -> null;
        }));
        inject(service, "batchRepository", proxy(BatchRepository.class, (p, m, a) ->
                "findBySnapshotId".equals(m.getName()) ? batch : null));
        inject(service, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));

        service.checkConfirmations();

        assertEquals(AnchorStatus.CONFIRMED, besuAnchor.getStatus());
        assertEquals(AnchorStatus.FAILED, polyAnchor.getStatus());
        assertEquals(BatchStatus.ACTIVE, batch.getStatus());
    }

    @Test
    void markBatchActiveAlsoRecoversAnchorFailedBatch() {
        MerkleSnapshot snapshot = MerkleSnapshot.builder().id(31L).build();
        Anchor anchor = new Anchor();
        anchor.setSnapshot(snapshot);

        Batch failedBatch = Batch.builder().id(11L).status(BatchStatus.ANCHOR_FAILED).build();
        inject(service, "batchRepository", proxy(BatchRepository.class, (p, m, a) ->
                "findBySnapshotId".equals(m.getName()) ? failedBatch : null));

        invokePrivate(service, "markBatchActive", anchor);
        assertEquals(BatchStatus.ACTIVE, failedBatch.getStatus());
    }

    @Test
    void checkConfirmationsUpdatesBlockNumberFromMinedReceipt() {
        BlockchainConfig cfg = new BlockchainConfig();
        cfg.setPrivateRequiredConfirmations(1);

        MerkleSnapshot snap = MerkleSnapshot.builder().id(6L).build();
        Anchor besuAnchor = Anchor.builder().id(3L).snapshot(snap)
                .chainName(BlockchainChainUtil.PRIVATE_CHAIN).blockchainTxHash("0xBESU")
                .status(AnchorStatus.SUBMITTED).blockNumber(0L).build();

        Batch batch = Batch.builder().id(12L).status(BatchStatus.ANCHORING).build();
        inject(service, "config", cfg);
        inject(service, "besuClient", new BesuClient() {
            @Override
            public int getConfirmations(String txHash) {
                return 2;
            }

            @Override
            public Long getMinedBlockNumber(String txHash) {
                return 42L;
            }
        });
        inject(service, "anchorService", proxy(AnchorService.class, (p, m, a) -> switch (m.getName()) {
            case "findByStatus" -> List.of(besuAnchor);
            case "merge" -> a[0];
            default -> null;
        }));
        inject(service, "batchRepository", proxy(BatchRepository.class, (p, m, a) ->
                "findBySnapshotId".equals(m.getName()) ? batch : null));
        inject(service, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));

        service.checkConfirmations();

        assertEquals(42L, besuAnchor.getBlockNumber());
        assertEquals(AnchorStatus.CONFIRMED, besuAnchor.getStatus());
        assertEquals(BatchStatus.ACTIVE, batch.getStatus());
    }

    @Test
    void bothTargetEnqueuesPublicRetryWhenPolygonThrows() {
        List<OutboxEvent> persistedOutbox = new ArrayList<>();
        List<Anchor> mergedAnchors = new ArrayList<>();
        BlockchainConfig cfg = new BlockchainConfig();
        cfg.setPublicRpcEndpoint("https://rpc.example");
        MerkleSnapshot snapshot = MerkleSnapshot.builder().id(77L).rootHash("0x" + "ab".repeat(32)).eventCount(3).build();

        inject(service, "config", cfg);
        inject(service, "besuClient", new BesuClient() {
            @Override public String sendTransaction(String data) { return "0xBESU_OK"; }
            @Override public long getCurrentBlockNumber() { return 12L; }
        });
        inject(service, "polygonClient", new PolygonClient() {
            @Override public String sendTransaction(String data) { throw new RuntimeException("Polygon RPC 429"); }
        });
        inject(service, "merkleSnapshotService", proxy(MerkleSnapshotService.class, (p, m, a) ->
                "findById".equals(m.getName()) ? snapshot : null));
        inject(service, "anchorService", proxy(AnchorService.class, (p, m, a) -> switch (m.getName()) {
            case "findBySnapshotId" -> List.of();
            case "merge" -> { mergedAnchors.add((Anchor) a[0]); yield a[0]; }
            default -> null;
        }));
        inject(service, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) -> switch (m.getName()) {
            case "existsProcessedByBatchIdHashAndSeq" -> false;
            case "existsPendingByBatchIdHashAndRange" -> false;
            case "findNextSeqByBatchIdHash" -> 5;
            case "persist" -> { persistedOutbox.add((OutboxEvent) a[0]); yield null; }
            default -> null;
        }));
        inject(service, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));

        String payload = "{\"batchId\":\"" + "0x" + "11".repeat(32) + "\",\"root\":\""
                + "0x" + "ab".repeat(32) + "\",\"fromSeq\":1,\"toSeq\":3,\"count\":3,\"snapshotId\":77}";
        OutboxEvent outbox = OutboxEvent.builder()
                .id(20L).batchIdHash("0x" + "11".repeat(32)).seq(4)
                .targetChain(OutboxTarget.BOTH).payload(payload).retryCount(0).build();

        invokePrivate(service, "processSingleEvent", outbox);

        assertEquals(1, mergedAnchors.size());
        assertEquals(BlockchainChainUtil.PRIVATE_CHAIN, mergedAnchors.get(0).getChainName());
        assertEquals(1, persistedOutbox.size());
        assertEquals(OutboxTarget.PUBLIC, persistedOutbox.get(0).getTargetChain());
        assertEquals(5, persistedOutbox.get(0).getSeq());
        assertEquals(OutboxEvent.OutboxStatus.PENDING, persistedOutbox.get(0).getStatus());
    }
}
