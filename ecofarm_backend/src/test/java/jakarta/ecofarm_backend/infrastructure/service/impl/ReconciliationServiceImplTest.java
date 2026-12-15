package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.util.BlockchainChainUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.PolygonClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.service.AnchorService;
import jakarta.ecofarm_backend.infrastructure.service.MerkleSnapshotService;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.invokePrivate;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class ReconciliationServiceImplTest {
    private ReconciliationServiceImpl service;
    private List<MerkleSnapshot> snapshots;
    private List<Anchor> anchors;

    @BeforeEach
    void setUp() {
        snapshots = List.of();
        anchors = List.of();
        service = new ReconciliationServiceImpl();
        inject(service, "config", new BlockchainConfig());
        inject(service, "snapshotService", proxy(MerkleSnapshotService.class, (p, m, a) ->
                "findAll".equals(m.getName()) ? snapshots : null));
        inject(service, "anchorService", proxy(AnchorService.class, (p, m, a) ->
                "findBySnapshotId".equals(m.getName()) ? anchors : null));
        inject(service, "besuClient", new BesuClient() {
            @Override
            public String getTransactionInput(String txHash) {
                return BESU_TX_INPUT;
            }
        });
        inject(service, "polygonClient", new PolygonClient());
    }

    private static final String ROOT = "0x" + "ab".repeat(32);
    private static final String BESU_TX_INPUT = "0x"
            + java.util.HexFormat.of().formatHex(
                    ("{\"rootHash\":\"" + ROOT + "\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8));

    private static MerkleSnapshot snapshot(Long id, String root) {
        return MerkleSnapshot.builder().id(id).rootHash(root)
                .batch(Batch.builder().id(1L).batchCode("DL-1").build()).build();
    }

    @Test
    void noSnapshotsReturnsEmptyList() {
        assertTrue(service.reconcileAll().isEmpty());
    }

    @Test
    void snapshotWithAnchorIsOk() {
        snapshots = List.of(snapshot(3L, ROOT));
        anchors = List.of(Anchor.builder().id(4L).chainName(BlockchainChainUtil.PRIVATE_CHAIN).blockchainTxHash("0xHASH").build());
        ReconciliationView item = service.reconcileAll().get(0);
        assertEquals(1L, item.batchId());
        assertEquals("DL-1", item.batchCode());
        assertEquals(ROOT, item.dbRoot());
        assertEquals(ROOT, item.privateRoot());
        assertEquals("OK", item.result());
    }

    @Test
    void tamperedDbRootIsReportedAsMismatch() {
        snapshots = List.of(snapshot(3L, "0x" + "cd".repeat(32)));
        anchors = List.of(Anchor.builder().id(4L).chainName(BlockchainChainUtil.PRIVATE_CHAIN).blockchainTxHash("0xHASH").build());
        ReconciliationView item = service.reconcileAll().get(0);
        assertEquals("MISMATCH_DB_PRIVATE", item.result());
    }

    @Test
    void snapshotWithoutAnchorIsMismatch() {
        snapshots = List.of(snapshot(3L, "0xROOT"));
        ReconciliationView item = service.reconcileAll().get(0);
        assertEquals("MISMATCH_DB_PRIVATE", item.result());
        assertNull(item.privateRoot());
    }

    @Test
    void snapshotWithoutIdSkipsAnchorLookup() {
        snapshots = List.of(MerkleSnapshot.builder().rootHash("0xROOT").build());
        ReconciliationView item = service.reconcileAll().get(0);
        assertEquals("MISMATCH_DB_PRIVATE", item.result());
        assertNull(item.batchId());
        assertEquals("BATCH-?", item.batchCode());
    }

    @Test
    void privateResolveResultBranches() {
        assertEquals("MISMATCH_DB_PRIVATE", invokePrivate(service, "resolveResult",
                "0xROOT", null, null, null, null));
        assertEquals("MISMATCH_DB_PRIVATE", invokePrivate(service, "resolveResult",
                "0xROOT", new Anchor(), null, null, null));
        assertEquals("MISMATCH_DB_PRIVATE", invokePrivate(service, "resolveResult",
                "0xROOT", new Anchor(), "0xDIFFERENT", null, null));
        assertEquals("OK", invokePrivate(service, "resolveResult",
                "0xROOT", new Anchor(), "0xroot", null, null));
        assertEquals("MISMATCH_DB_PUBLIC", invokePrivate(service, "resolveResult",
                "0xROOT", new Anchor(), "0xROOT", new Anchor(), "0xWRONG"));
        assertEquals("OK", invokePrivate(service, "resolveResult",
                "0xROOT", new Anchor(), "0xROOT", new Anchor(), "0xROOT"));
        assertEquals("OK", invokePrivate(service, "resolveResult",
                "0xROOT", null, null, new Anchor(), "0xroot"));
        assertEquals("MISMATCH_DB_PUBLIC", invokePrivate(service, "resolveResult",
                "0xROOT", null, null, new Anchor(), null));
        assertEquals("MISMATCH_DB_PUBLIC", invokePrivate(service, "resolveResult",
                "0xROOT", null, null, new Anchor(), "0xWRONG"));
    }

    @Test
    void publicOnlySnapshotFromDailyAnchorReconcilesOk() {
        snapshots = List.of(snapshot(3L, ROOT));
        anchors = List.of(Anchor.builder().id(5L).chainName(BlockchainChainUtil.PUBLIC_CHAIN).blockchainTxHash("0xPOLY").build());
        inject(service, "polygonClient", new PolygonClient() {
            @Override
            public String getTransactionInput(String txHash) {
                return BESU_TX_INPUT;
            }
        });

        ReconciliationView item = service.reconcileAll().get(0);
        assertNull(item.privateRoot());
        assertEquals(ROOT, item.publicRoot());
        assertEquals("OK", item.result());
    }

    @Test
    void readRootReturnsNullForBlankHash() {
        assertNull(invokePrivate(service, "readRoot", new Anchor(), false));
        assertNull(invokePrivate(service, "readRoot", Anchor.builder().blockchainTxHash("  ").build(), true));
    }
}
