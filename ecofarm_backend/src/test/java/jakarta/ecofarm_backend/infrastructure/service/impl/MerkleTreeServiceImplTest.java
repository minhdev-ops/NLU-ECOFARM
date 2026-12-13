package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.service.MerkleBatchingService.BatchResult;
import jakarta.ecofarm_backend.infrastructure.service.MerkleTreeService.MerkleResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MerkleTreeServiceImplTest {
    private final MerkleTreeServiceImpl service = new MerkleTreeServiceImpl();
    private final MerkleBatchingServiceImpl batchingService = new MerkleBatchingServiceImpl();

    private static CultivationEvent event(int seq, String eventData) {
        return CultivationEvent.builder().seq(seq).eventData(eventData).build();
    }

    @Test
    void singleLeafRootEqualsLeafHash() {
        MerkleResult result = service.buildTree(123L, List.of(event(1, "{\"v\":1}")));
        assertEquals(1, result.leafHashes().size());
        assertEquals(result.leafHashes().get(0), result.merkleRoot());
        assertTrue(result.merkleRoot().startsWith("0x"));
        assertEquals(66, result.merkleRoot().length());
    }

    @Test
    void matchesMerkleBatchingServiceRootAndLeaves() {
        List<CultivationEvent> events = List.of(
                event(1, "{\"v\":\"a\"}"),
                event(2, "{\"v\":\"b\"}"),
                event(3, "{\"v\":\"c\"}")
        );
        MerkleResult tree = service.buildTree("BATCH-2026", events);
        BatchResult batch = batchingService.buildBatch(events, "BATCH-2026");

        assertEquals(batch.leafHashes(), tree.leafHashes());
        assertEquals(batch.merkleRoot(), tree.merkleRoot());
    }

    @Test
    void buildIsDeterministicForSameInput() {
        List<CultivationEvent> events = List.of(event(1, "{\"v\":\"a\"}"), event(2, "{\"v\":\"b\"}"), event(3, "{\"v\":\"c\"}"));
        MerkleResult first = service.buildTree(7L, events);
        MerkleResult second = service.buildTree(7L, events);
        assertEquals(first.merkleRoot(), second.merkleRoot());
        assertEquals(first.leafHashes(), second.leafHashes());
        assertEquals(first.leavesJson(), second.leavesJson());
    }

    @Test
    void saltAndOrderChangeRootWithThreeLeaves() {
        List<CultivationEvent> events = List.of(event(1, "{\"v\":\"a\"}"), event(2, "{\"v\":\"b\"}"), event(3, "{\"v\":\"c\"}"));
        String salted = service.buildTree(7L, events).merkleRoot();
        String unsalted = service.buildTree((Long) null, events).merkleRoot();
        String reordered = service.buildTree(7L, List.of(event(1, "{\"v\":\"a\"}"), event(3, "{\"v\":\"c\"}"), event(2, "{\"v\":\"b\"}"))).merkleRoot();
        assertNotEquals(salted, unsalted);
        assertNotEquals(salted, reordered);
        assertEquals(unsalted, service.buildTree(0L, events).merkleRoot());
    }

    @Test
    void oddLeafCountDuplicatesLastLeaf() {
        MerkleResult two = service.buildTree(1L, List.of(event(1, "{\"v\":\"a\"}"), event(2, "{\"v\":\"b\"}")));
        MerkleResult three = service.buildTree(1L, List.of(event(1, "{\"v\":\"a\"}"), event(2, "{\"v\":\"b\"}"), event(2, "{\"v\":\"b\"}")));

        assertEquals(3, three.leafHashes().size());
        assertEquals(two.leafHashes().get(0), three.leafHashes().get(0));
        assertEquals(two.leafHashes().get(1), three.leafHashes().get(1));
        assertEquals(three.leafHashes().get(1), three.leafHashes().get(2));
    }

    @Test
    void emptyEventsThrow() {
        assertThrows(IllegalArgumentException.class, () -> service.buildTree((Long) null, List.of()));
    }

    @Test
    void nullEventDataTreatedAsEmptyString() {
        MerkleResult a = service.buildTree(1L, List.of(event(1, null)));
        MerkleResult b = service.buildTree(1L, List.of(event(1, "")));
        assertEquals(a.merkleRoot(), b.merkleRoot());
    }
}
