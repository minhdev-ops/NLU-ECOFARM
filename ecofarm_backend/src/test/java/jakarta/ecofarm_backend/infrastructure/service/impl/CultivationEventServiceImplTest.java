package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.util.CanonicalJsonUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.CultivationEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class CultivationEventServiceImplTest {

    private CultivationEventServiceImpl service;
    private Batch batch;
    private User user;
    private AtomicInteger saveCallCount;

    @BeforeEach
    void setUp() {
        service = new CultivationEventServiceImpl();
        saveCallCount = new AtomicInteger(0);

        user = User.builder().id(1L).build();
        batch = Batch.builder().id(10L).build();

        CultivationEventRepository repository = proxy(CultivationEventRepository.class, (p, m, args) -> switch (m.getName()) {
            case "findTopByBatchIdOrderBySeqDesc" -> Optional.empty();
            case "save" -> {
                saveCallCount.incrementAndGet();
                yield args[0];
            }
            default -> null;
        });
        inject(service, "cultivationEventRepository", repository);
    }

    @Test
    void saveSetsPrevHashToGenesisForFirstEvent() {
        CultivationEvent event = newEvent(1, "{\"seq\":1}");

        CultivationEvent saved = service.save(event);

        assertSame(event, saved);
        assertEquals("{\"seq\":1}", saved.getEventData());
        assertEquals("0x" + "0".repeat(64), saved.getPrevHash());
        assertEquals(1, saveCallCount.get());
    }

    @Test
    void saveSetsPrevHashToLastEventDataHash() {
        CultivationEvent first = newEvent(1, "{\"seq\":1}");
        CultivationEvent second = newEvent(2, "{\"seq\":2}");

        inject(service, "cultivationEventRepository", proxy(CultivationEventRepository.class, (p, m, args) -> switch (m.getName()) {
            case "findTopByBatchIdOrderBySeqDesc" -> Optional.of(first);
            case "save" -> args[0];
            default -> null;
        }));

        CultivationEvent saved = service.save(second);

        assertEquals(CanonicalJsonUtil.hashJson(first.getEventData()), saved.getPrevHash());
    }

    @Test
    void savePreservesExplicitPrevHash() {
        CultivationEvent event = newEvent(2, "{\"seq\":2}");
        event.setPrevHash("0xexplicit");

        CultivationEvent saved = service.save(event);

        assertEquals("0xexplicit", saved.getPrevHash());
    }

    @Test
    void hashJsonMatchesCanonicalHash() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("z", 1);
        payload.put("a", "x");

        String json = CanonicalJsonUtil.toCanonicalJson(payload);
        assertEquals(CanonicalJsonUtil.hash(payload), CanonicalJsonUtil.hashJson(json));
    }

    @Test
    void canonicalJsonProducesSameOutputForSameInput() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("z", 1);
        payload.put("a", "x");
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("c", 3);
        nested.put("b", 2);
        payload.put("nested", nested);

        String first = CanonicalJsonUtil.toCanonicalJson(payload);
        for (int i = 1; i < 100; i++) {
            String next = CanonicalJsonUtil.toCanonicalJson(payload);
            assertEquals(first, next, "iteration " + i);
        }
    }

    @Test
    void canonicalJsonHashDeterministic() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("z", 1);
        payload.put("a", "x");

        String first = CanonicalJsonUtil.hash(payload);
        for (int i = 1; i < 100; i++) {
            String next = CanonicalJsonUtil.hash(payload);
            assertEquals(first, next, "iteration " + i);
        }
        assertTrue(first.startsWith("0x"));
        assertEquals(66, first.length());
    }

    private CultivationEvent newEvent(int seq, String eventData) {
        return CultivationEvent.builder()
                .batch(batch)
                .seq(seq)
                .eventType(EventType.SOWING)
                .status(EventChainStatus.PENDING)
                .reviewStatus(EventReviewStatus.UNREVIEWED)
                .recordedBy(user)
                .recordedAt(System.currentTimeMillis())
                .eventData(eventData)
                .build();
    }
}
