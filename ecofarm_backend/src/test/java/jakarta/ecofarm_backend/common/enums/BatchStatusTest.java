package jakarta.ecofarm_backend.common.enums;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BatchStatusTest {

    @Test
    void fullHappyPath() {
        BatchStatus status = BatchStatus.DRAFT;
        status = status.fire(BatchEvent.SEED);
        assertEquals(BatchStatus.SEEDED, status);
        status = status.fire(BatchEvent.REACH_TWO_LEAVES);
        assertEquals(BatchStatus.TWO_LEAVES, status);
        status = status.fire(BatchEvent.REACH_SIX_LEAVES);
        assertEquals(BatchStatus.SIX_LEAVES, status);
        status = status.fire(BatchEvent.TRAIN_VINE);
        assertEquals(BatchStatus.VINE_TRAINING, status);
        status = status.fire(BatchEvent.TOP_VINE);
        assertEquals(BatchStatus.TOPPING, status);
        status = status.fire(BatchEvent.SELECT_FLOWER);
        assertEquals(BatchStatus.FLOWER_SELECTION, status);
        status = status.fire(BatchEvent.POLLINATE);
        assertEquals(BatchStatus.POLLINATED, status);
        status = status.fire(BatchEvent.SELECT_FRUIT);
        assertEquals(BatchStatus.FRUIT_SELECTION, status);
        status = status.fire(BatchEvent.GROW_FRUIT);
        assertEquals(BatchStatus.FRUIT_GROWING, status);
        status = status.fire(BatchEvent.START_NETTING);
        assertEquals(BatchStatus.NETTING, status);
        status = status.fire(BatchEvent.START_SWEETENING);
        assertEquals(BatchStatus.SWEETENING, status);
        status = status.fire(BatchEvent.START_QUARANTINE);
        assertEquals(BatchStatus.QUARANTINE, status);
        status = status.fire(BatchEvent.START_SAMPLE_TESTING);
        assertEquals(BatchStatus.SAMPLE_TESTING, status);
        status = status.fire(BatchEvent.HARVEST);
        assertEquals(BatchStatus.HARVESTED, status);
        status = status.fire(BatchEvent.START_ANCHORING);
        assertEquals(BatchStatus.ANCHORING, status);
        status = status.fire(BatchEvent.ANCHOR_CONFIRMED);
        assertEquals(BatchStatus.ACTIVE, status);
        status = status.fire(BatchEvent.SHIP);
        assertEquals(BatchStatus.SHIPPED, status);
        status = status.fire(BatchEvent.RECALL);
        assertEquals(BatchStatus.RECALLED, status);
    }

    @Test
    void newLifecycleEventsAdvanceStages() {
        BatchStatus status = BatchStatus.DRAFT.fire(BatchEvent.SEED);
        status = status.fire(BatchEvent.REACH_TWO_LEAVES);
        assertEquals(BatchStatus.TWO_LEAVES, status);
        status = status.fire(BatchEvent.REACH_SIX_LEAVES);
        assertEquals(BatchStatus.SIX_LEAVES, status);
        status = status.fire(BatchEvent.TRAIN_VINE);
        assertEquals(BatchStatus.VINE_TRAINING, status);
        status = status.fire(BatchEvent.TOP_VINE);
        assertEquals(BatchStatus.TOPPING, status);
        status = status.fire(BatchEvent.SELECT_FLOWER);
        assertEquals(BatchStatus.FLOWER_SELECTION, status);
        status = status.fire(BatchEvent.POLLINATE);
        status = status.fire(BatchEvent.SELECT_FRUIT);
        assertEquals(BatchStatus.FRUIT_SELECTION, status);
        status = status.fire(BatchEvent.GROW_FRUIT);
        assertEquals(BatchStatus.FRUIT_GROWING, status);
        status = status.fire(BatchEvent.START_NETTING);
        assertEquals(BatchStatus.NETTING, status);
        status = status.fire(BatchEvent.START_SWEETENING);
        assertEquals(BatchStatus.SWEETENING, status);
    }

    @Test
    void failureAndRetryBranches() {
        Set<BatchStatus> rejectable = EnumSet.range(BatchStatus.SEEDED, BatchStatus.HARVESTED);
        for (BatchStatus status : rejectable) {
            assertTrue(status.canFire(BatchEvent.REJECT), () -> status + " should allow REJECT");
            assertEquals(BatchStatus.REJECTED, status.fire(BatchEvent.REJECT));
        }
        assertFalse(BatchStatus.DRAFT.canFire(BatchEvent.REJECT));
        assertEquals(BatchStatus.ANCHOR_FAILED, BatchStatus.ANCHORING.fire(BatchEvent.ANCHOR_FAILED));
        assertEquals(BatchStatus.ANCHORING, BatchStatus.ANCHOR_FAILED.fire(BatchEvent.RETRY_ANCHORING));
        assertEquals(BatchStatus.RECALLED, BatchStatus.ACTIVE.fire(BatchEvent.RECALL));
    }

    @Test
    void cancelShipmentReturnsToActive() {
        assertTrue(BatchStatus.SHIPPED.canFire(BatchEvent.CANCEL_SHIPMENT));
        assertEquals(BatchStatus.ACTIVE, BatchStatus.SHIPPED.fire(BatchEvent.CANCEL_SHIPMENT));
        assertFalse(BatchStatus.ACTIVE.canFire(BatchEvent.CANCEL_SHIPMENT));
        assertThrows(IllegalStateException.class,
                () -> BatchStatus.ACTIVE.fire(BatchEvent.CANCEL_SHIPMENT));
    }

    @Test
    void terminalStatesHaveNoTransitions() {
        for (BatchEvent event : BatchEvent.values()) {
            assertFalse(BatchStatus.REJECTED.canFire(event));
            assertFalse(BatchStatus.RECALLED.canFire(event));
        }
    }

    @Test
    void invalidFireThrows() {
        assertThrows(IllegalStateException.class, () -> BatchStatus.DRAFT.fire(BatchEvent.HARVEST));
        assertThrows(IllegalStateException.class, () -> BatchStatus.ACTIVE.fire(BatchEvent.SEED));
    }

    @Test
    void onlyPostHarvestStatusesAreLocked() {
        Set<BatchStatus> lockedStatuses = EnumSet.of(
                BatchStatus.ANCHORING,
                BatchStatus.ANCHOR_FAILED,
                BatchStatus.ACTIVE,
                BatchStatus.SHIPPED,
                BatchStatus.RECALLED
        );
        for (BatchStatus status : BatchStatus.values()) {
            assertEquals(lockedStatuses.contains(status), status.isLocked(),
                    () -> "Unexpected locked flag for " + status);
        }
    }
}
