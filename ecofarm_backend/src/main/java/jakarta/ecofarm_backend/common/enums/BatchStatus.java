package jakarta.ecofarm_backend.common.enums;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

public enum BatchStatus {
    DRAFT,
    SEEDED,
    TWO_LEAVES,
    SIX_LEAVES,
    VINE_TRAINING,
    TOPPING,
    FLOWER_SELECTION,
    POLLINATED,
    FRUIT_SELECTION,
    FRUIT_GROWING,
    NETTING,
    SWEETENING,
    QUARANTINE,
    SAMPLE_TESTING,
    HARVESTED,
    REJECTED,
    ANCHORING(true),
    ANCHOR_FAILED(true),
    ACTIVE(true),
    SHIPPED(true),
    RECALLED(true);

    private final boolean locked;
    private static final Map<BatchStatus, Map<BatchEvent, BatchStatus>> TRANSITIONS;

    BatchStatus() {
        this(false);
    }

    BatchStatus(boolean locked) {
        this.locked = locked;
    }

    public boolean isLocked() {
        return locked;
    }

    static {
        Map<BatchStatus, Map<BatchEvent, BatchStatus>> map = new EnumMap<>(BatchStatus.class);
        map.put(DRAFT, transitions(BatchEvent.SEED, SEEDED));
        map.put(SEEDED, transitions(
                BatchEvent.REACH_TWO_LEAVES, TWO_LEAVES,
                BatchEvent.REJECT, REJECTED));
        map.put(TWO_LEAVES, transitions(
                BatchEvent.REACH_SIX_LEAVES, SIX_LEAVES,
                BatchEvent.REJECT, REJECTED));
        map.put(SIX_LEAVES, transitions(
                BatchEvent.TRAIN_VINE, VINE_TRAINING,
                BatchEvent.REJECT, REJECTED));
        map.put(VINE_TRAINING, transitions(
                BatchEvent.TOP_VINE, TOPPING,
                BatchEvent.REJECT, REJECTED));
        map.put(TOPPING, transitions(
                BatchEvent.SELECT_FLOWER, FLOWER_SELECTION,
                BatchEvent.REJECT, REJECTED));
        map.put(FLOWER_SELECTION, transitions(
                BatchEvent.POLLINATE, POLLINATED,
                BatchEvent.REJECT, REJECTED));
        map.put(POLLINATED, transitions(
                BatchEvent.SELECT_FRUIT, FRUIT_SELECTION,
                BatchEvent.REJECT, REJECTED));
        map.put(FRUIT_SELECTION, transitions(
                BatchEvent.GROW_FRUIT, FRUIT_GROWING,
                BatchEvent.REJECT, REJECTED));
        map.put(FRUIT_GROWING, transitions(
                BatchEvent.START_NETTING, NETTING,
                BatchEvent.REJECT, REJECTED));
        map.put(NETTING, transitions(
                BatchEvent.START_SWEETENING, SWEETENING,
                BatchEvent.REJECT, REJECTED));
        map.put(SWEETENING, transitions(
                BatchEvent.START_QUARANTINE, QUARANTINE,
                BatchEvent.REJECT, REJECTED));
        map.put(QUARANTINE, transitions(
                BatchEvent.START_SAMPLE_TESTING, SAMPLE_TESTING,
                BatchEvent.REJECT, REJECTED));
        map.put(SAMPLE_TESTING, transitions(
                BatchEvent.HARVEST, HARVESTED,
                BatchEvent.REJECT, REJECTED));
        map.put(HARVESTED, transitions(
                BatchEvent.START_ANCHORING, ANCHORING,
                BatchEvent.REJECT, REJECTED));
        map.put(ANCHORING, transitions(
                BatchEvent.ANCHOR_CONFIRMED, ACTIVE,
                BatchEvent.ANCHOR_FAILED, ANCHOR_FAILED));
        map.put(ANCHOR_FAILED, transitions(BatchEvent.RETRY_ANCHORING, ANCHORING));
        map.put(ACTIVE, transitions(
                BatchEvent.SHIP, SHIPPED,
                BatchEvent.RECALL, RECALLED));
        map.put(SHIPPED, transitions(
                BatchEvent.RECALL, RECALLED,
                BatchEvent.CANCEL_SHIPMENT, ACTIVE));
        map.put(REJECTED, transitions());
        map.put(RECALLED, transitions());
        TRANSITIONS = Collections.unmodifiableMap(map);
    }

    private static Map<BatchEvent, BatchStatus> transitions(Object... pairs) {
        Map<BatchEvent, BatchStatus> map = new EnumMap<>(BatchEvent.class);
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((BatchEvent) pairs[i], (BatchStatus) pairs[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }

    public BatchStatus fire(BatchEvent event) {
        BatchStatus target = TRANSITIONS.get(this).get(event);
        if (target == null) {
            throw new IllegalStateException("Invalid transition from " + this + " with event " + event);
        }
        return target;
    }

    public boolean canFire(BatchEvent event) {
        return TRANSITIONS.get(this).containsKey(event);
    }
}
