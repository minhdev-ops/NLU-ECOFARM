package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.util.BlockchainChainUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.service.AnchorService;
import jakarta.ecofarm_backend.infrastructure.service.AnchorStatusView;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.MerkleSnapshotService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationPageView;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationService;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class BlockchainServiceImplTest {
    private BlockchainServiceImpl service;
    private MerkleSnapshot snapshot;
    private Anchor anchor;
    private int persisted;
    private int outboxPersisted;

    @BeforeEach
    void setUp() {
        snapshot = MerkleSnapshot.builder().id(3L).rootHash("0xROOT").eventCount(5)
                .batch(Batch.builder().id(1L).batchCode("DL-1").build()).build();
        anchor = Anchor.builder().id(4L).chainName(BlockchainChainUtil.PRIVATE_CHAIN)
                .status(AnchorStatus.CONFIRMED).blockchainTxHash("0xHASH").snapshot(snapshot).build();
        persisted = 0;
        outboxPersisted = 0;

        service = new BlockchainServiceImpl();
        inject(service, "config", new BlockchainConfig());
        inject(service, "snapshotService", proxy(MerkleSnapshotService.class, (p, m, a) ->
                "findByBatchId".equals(m.getName()) ? snapshot : null));
        inject(service, "batchService", proxy(BatchService.class, (p, m, a) ->
                "findById".equals(m.getName()) ? Batch.builder().id(1L).status(BatchStatus.ACTIVE).build() : null));
        inject(service, "anchorService", proxy(AnchorService.class, (p, m, a) -> switch (m.getName()) {
            case "findBySnapshotId" -> List.of(anchor);
            case "findById" -> anchor;
            case "findPage" -> List.of();
            case "count" -> 0L;
            case "persist" -> { persisted++; yield null; }
            default -> throw new AssertionError("Unexpected: " + m.getName());
        }));
        inject(service, "reconciliationService", proxy(ReconciliationService.class, (p, m, a) -> List.of(
                new ReconciliationView(1L, null, null, null, null, "OK"),
                new ReconciliationView(2L, null, null, null, null, "MISMATCH_DB_PRIVATE"))));
        inject(service, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findNextSeqByBatchIdHash" -> 1;
            case "persist" -> { outboxPersisted++; yield null; }
            case "findLatestProcessedByBatchIdHash" -> Optional.empty();
            default -> throw new AssertionError("Unexpected: " + m.getName());
        }));
    }

    @Test
    void retryWithoutSnapshotIsRejected() {
        anchor.applyStatus(AnchorStatus.FAILED);
        anchor.setSnapshot(null);
        assertThrows(ConflictException.class, () -> service.retryAnchor(4L));
        assertEquals(0, outboxPersisted);
    }

    @Test
    void reconciliationFiltersMismatchesAndPaginates() {
        ReconciliationPageView all = service.getReconciliation(0, 1, false);
        assertEquals(2, all.totalElements());
        assertEquals(2, all.totalPages());
        assertEquals(1, all.content().size());

        ReconciliationPageView mismatch = service.getReconciliation(0, 10, true);
        assertEquals(1, mismatch.totalElements());
        assertEquals("MISMATCH_DB_PRIVATE", mismatch.content().get(0).result());
    }

    @Test
    void documentsCurrentNegativePageCrash() {
        assertThrows(IndexOutOfBoundsException.class, () -> service.getReconciliation(-1, 10, false));
    }

    @Test
    void noSnapshotReportsBatchAndPendingPublicChain() {
        snapshot = null;
        AnchorStatusView status = service.getAnchorStatus(1L);
        assertEquals("ACTIVE", status.batchStatus());
        assertFalse(status.privateChain().finalized());
        assertEquals("PENDING", status.publicChain().status());
        assertEquals(12, status.publicChain().requiredConfirmations());
        assertEquals(0, status.attempts());
    }

    @Test
    void confirmedAnchorIsReportedFinalized() {
        AnchorStatusView status = service.getAnchorStatus(1L);
        assertTrue(status.privateChain().finalized());
        assertEquals("0xHASH", status.privateChain().txHash());
        assertEquals("PENDING", status.publicChain().status());
        assertEquals(1, status.attempts());
        assertEquals("ACTIVE", status.batchStatus());
    }

    @Test
    void publicAnchorDoesNotLeakIntoPrivateChain() {
        Anchor privateAnchor = Anchor.builder().id(4L).chainName(BlockchainChainUtil.PRIVATE_CHAIN)
                .status(AnchorStatus.CONFIRMED).blockchainTxHash("0xPRIVATE").build();
        Anchor publicAnchor = Anchor.builder().id(9L).chainName(BlockchainChainUtil.PUBLIC_CHAIN)
                .status(AnchorStatus.CONFIRMED).blockchainTxHash("0xPUBLIC").build();
        inject(service, "anchorService", proxy(AnchorService.class, (p, m, a) -> switch (m.getName()) {
            case "findBySnapshotId" -> List.of(privateAnchor, publicAnchor);
            default -> throw new AssertionError("Unexpected: " + m.getName());
        }));

        AnchorStatusView status = service.getAnchorStatus(1L);

        assertEquals("0xPRIVATE", status.privateChain().txHash());
        assertTrue(status.privateChain().finalized());
        assertEquals("0xPUBLIC", status.publicChain().blockchainTxHash());
        assertEquals("CONFIRMED", status.publicChain().status());
    }

    @Test
    void failedAnchorIsNotFinalized() {
        anchor.applyStatus(AnchorStatus.FAILED);
        AnchorStatusView status = service.getAnchorStatus(1L);
        assertFalse(status.privateChain().finalized());
        assertEquals("PENDING", status.publicChain().status());
    }

    @Test
    void retryMovesFailedAnchorBackToPending() {
        anchor.applyStatus(AnchorStatus.FAILED);
        Anchor result = service.retryAnchor(4L);
        assertEquals(AnchorStatus.PENDING, result.getStatus());
        assertNull(result.getAnchoredAt());
        assertEquals(1, persisted);
        assertEquals(1, outboxPersisted);
    }

    @Test
    void confirmedAnchorCannotBeRetried() {
        ConflictException ex = assertThrows(ConflictException.class, () -> service.retryAnchor(4L));
        assertEquals(ErrorCode.ANCHOR_NOT_RETRYABLE.getCode(), ex.getCode());
        assertEquals(0, persisted);
    }

    @Test
    void missingAnchorIsNotFound() {
        anchor = null;
        assertThrows(EntityNotFoundException.class, () -> service.retryAnchor(4L));
    }

    @Test
    void retryAnchorMovesAnchorFailedBatchBackToAnchoring() {
        anchor.applyStatus(AnchorStatus.FAILED);
        Batch failedBatch = Batch.builder().id(1L).batchCode("DL-1").status(BatchStatus.ANCHOR_FAILED).build();
        snapshot.setBatch(failedBatch);
        java.util.concurrent.atomic.AtomicReference<Batch> savedBatch = new java.util.concurrent.atomic.AtomicReference<>();
        inject(service, "batchService", proxy(BatchService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> failedBatch;
            case "save" -> { savedBatch.set((Batch) a[0]); yield a[0]; }
            default -> null;
        }));

        Anchor result = service.retryAnchor(4L);
        assertEquals(AnchorStatus.PENDING, result.getStatus());
        assertEquals(BatchStatus.ANCHORING, failedBatch.getStatus());
        assertSame(failedBatch, savedBatch.get());
    }

    @Test
    void triggerProcessOutboxRequeuesFailedBeforeProcessing() {
        java.util.List<String> order = new java.util.ArrayList<>();
        inject(service, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) -> {
            if ("requeueFailed".equals(m.getName())) {
                order.add("requeueFailed");
                return 3;
            }
            return null;
        }));
        inject(service, "anchoringService", proxy(jakarta.ecofarm_backend.infrastructure.service.BlockchainAnchoringService.class, (p, m, a) -> {
            if ("processOutbox".equals(m.getName())) {
                order.add("processOutbox");
            }
            return null;
        }));

        jakarta.ecofarm_backend.infrastructure.service.OutboxProcessView view = service.triggerProcessOutbox();
        assertEquals(java.util.List.of("requeueFailed", "processOutbox"), order);
        assertTrue(view.triggered());
        assertTrue(view.message().contains("3"));
    }
}
