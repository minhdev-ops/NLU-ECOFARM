package jakarta.ecofarm_backend.modules.event.facade.impl;

import jakarta.ecofarm_backend.common.enums.AmendReason;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.ecofarm_backend.common.enums.TaskStatus;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.UnprocessableEntityException;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.BatchTask;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.BatchTaskService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.infrastructure.service.VarietyService;
import jakarta.ecofarm_backend.infrastructure.service.impl.EventSchemaServiceImpl;
import jakarta.ecofarm_backend.modules.event.dto.AmendEventRequest;
import jakarta.ecofarm_backend.modules.event.dto.EventResponse;
import jakarta.ecofarm_backend.support.TestDoubles;
import jakarta.ws.rs.core.SecurityContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.security.Principal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class EventFacadeAmendTest {

    private EventFacadeImpl facade;
    private Batch batch;
    private User engineer;
    private User farmer;
    private CultivationEvent targetEvent;
    private BatchTask linkedTask;
    private List<OutboxEvent> persistedOutbox;
    private List<CultivationEvent> storedEvents;
    private AtomicLong nextEventId;
    private AtomicInteger nextSeq;
    private long actorId;

    @BeforeEach
    void setUp() {
        facade = new EventFacadeImpl();
        persistedOutbox = new ArrayList<>();
        storedEvents = new ArrayList<>();
        nextEventId = new AtomicLong(100L);
        nextSeq = new AtomicInteger(1);
        actorId = 10L;

        engineer = User.builder().id(10L).fullName("KS An").email("ks@ecofarm.local").build();
        farmer = User.builder().id(20L).fullName("Nông dân Bình").email("nd@ecofarm.local").build();
        batch = Batch.builder().id(1L).batchCode("DL-GH1-011226").status(BatchStatus.FRUIT_GROWING).build();

        targetEvent = CultivationEvent.builder()
                .id(50L)
                .batch(batch)
                .seq(1)
                .eventType(EventType.IRRIGATE)
                .status(EventChainStatus.PENDING)
                .reviewStatus(EventReviewStatus.UNREVIEWED)
                .recordedBy(farmer)
                .recordedAt(System.currentTimeMillis() - 60_000L)
                .eventData("{\"data\":{\"waterLiters\":10,\"appliedAt\":\"2026-12-10T08:00:00.000Z\"}}")
                .build();

        linkedTask = BatchTask.builder()
                .id(77L)
                .batch(batch)
                .taskType(EventType.IRRIGATE)
                .worker(farmer)
                .assignedBy(engineer)
                .status(TaskStatus.COMPLETED)
                .completedAt(System.currentTimeMillis() - 60_000L)
                .completionEvent(targetEvent)
                .build();
        storedEvents.add(targetEvent);

        CurrentUserUtil currentUser = new CurrentUserUtil();
        TestDoubles.inject(currentUser, "securityContext", new SecurityContext() {
            @Override
            public Principal getUserPrincipal() {
                return UserSecurityDetailsPrincipal.builder()
                        .id(actorId)
                        .email("ks@ecofarm.local")
                        .roles(Set.of("ENGINEER"))
                        .build();
            }

            @Override public boolean isUserInRole(String role) { return "ENGINEER".equals(role); }
            @Override public boolean isSecure() { return false; }
            @Override public String getAuthenticationScheme() { return "Cookie"; }
        });

        BatchService batchService = TestDoubles.proxy(BatchService.class, (p, m, args) -> switch (m.getName()) {
            case "findById" -> batch;
            case "findAssignments" -> List.of();
            case "save" -> args[0];
            default -> null;
        });

        CultivationEventService eventService = TestDoubles.proxy(CultivationEventService.class, (p, m, args) -> switch (m.getName()) {
            case "findById" -> {
                Long id = (Long) args[0];
                yield storedEvents.stream().filter(e -> id.equals(e.getId())).findFirst();
            }
            case "findLatestAmendment" -> {
                Long originalId = (Long) args[0];
                yield storedEvents.stream()
                        .filter(e -> e.getAmendsEvent() != null && originalId.equals(e.getAmendsEvent().getId()))
                        .filter(e -> e.getStatus() != EventChainStatus.SUPERSEDED)
                        .max((a, b) -> Long.compare(a.getId(), b.getId()));
            }
            case "findTopByBatchIdOrderBySeqDesc" -> Optional.of(targetEvent);
            case "save" -> {
                CultivationEvent saved = (CultivationEvent) args[0];
                if (saved.getId() == null) {
                    TestDoubles.inject(saved, "id", nextEventId.getAndIncrement());
                    storedEvents.add(saved);
                }
                yield saved;
            }
            default -> null;
        });

        OutboxEventService outboxService = TestDoubles.proxy(OutboxEventService.class, (p, m, args) -> switch (m.getName()) {
            case "findNextSeqByBatchIdHash" -> nextSeq.incrementAndGet();
            case "persist" -> {
                persistedOutbox.add((OutboxEvent) args[0]);
                yield null;
            }
            default -> null;
        });

        UserService userService = TestDoubles.proxy(UserService.class, (p, m, args) -> switch (m.getName()) {
            case "findById" -> Long.valueOf(10L).equals(args[0]) ? Optional.of(engineer) : Optional.of(farmer);
            default -> Optional.empty();
        });

        BatchTaskService batchTaskService = TestDoubles.proxy(BatchTaskService.class, (p, m, args) -> switch (m.getName()) {
            case "findByCompletionEventId" ->
                    linkedTask.getCompletionEvent() != null && Long.valueOf(50L).equals(args[0])
                            ? Optional.of(linkedTask) : Optional.empty();
            case "findByBatchAndStatus" -> List.of();
            case "save" -> args[0];
            default -> null;
        });

        TestDoubles.inject(facade, "currentUser", currentUser);
        TestDoubles.inject(facade, "batchService", batchService);
        TestDoubles.inject(facade, "cultivationEventService", eventService);
        TestDoubles.inject(facade, "outboxEventService", outboxService);
        TestDoubles.inject(facade, "userService", userService);
        TestDoubles.inject(facade, "batchTaskService", batchTaskService);
        TestDoubles.inject(facade, "eventSchemaService", new EventSchemaServiceImpl());
        TestDoubles.inject(facade, "varietyService", TestDoubles.proxy(VarietyService.class, (p, m, args) -> null));
    }

    @Test
    void amendOwnEventSucceedsAndApprovesAmendedEventImmediately() {
        targetEvent.setRecordedBy(engineer);
        linkedTask.setCompletionEvent(null);

        AmendEventRequest req = amendRequest(AmendReason.WRONG_QUANTITY, "Sửa lại lượng nước");
        EventResponse res = facade.amend(50L, req).getData();

        assertEquals(EventReviewStatus.APPROVED.name(), res.getReviewStatus());
        assertEquals(EventChainStatus.CONFIRMED.name(), res.getStatus());
        assertEquals(50L, res.getAmendsEventId());
        assertEquals(AmendReason.WRONG_QUANTITY.name(), res.getAmendReason());
        assertEquals(EventChainStatus.SUPERSEDED, targetEvent.getStatus());
        assertEquals(1, persistedOutbox.size());
        assertEquals(OutboxTarget.BOTH, persistedOutbox.get(0).getTargetChain());
    }

    @Test
    void amendWithTaskNotCompletedOrPoorQualityReopensLinkedTask() {
        targetEvent.setReviewStatus(EventReviewStatus.UNREVIEWED);
        AmendEventRequest req = amendRequest(AmendReason.POOR_QUALITY, "Tưới chưa đủ ẩm gốc, cần làm lại");
        facade.amend(50L, req);

        assertEquals(TaskStatus.ASSIGNED, linkedTask.getStatus());
        assertNull(linkedTask.getCompletedAt());
        assertNull(linkedTask.getCompletionEvent());
        assertEquals(EventChainStatus.SUPERSEDED, targetEvent.getStatus());
    }

    @Test
    void amendWithTaskCompletedUpdatesTaskCompletionEventToAmendedEvent() {
        targetEvent.setReviewStatus(EventReviewStatus.UNREVIEWED);
        AmendEventRequest req = amendRequest(AmendReason.TASK_COMPLETED, "Đã kiểm tra thực tế đạt chuẩn");
        EventResponse res = facade.amend(50L, req).getData();

        assertEquals(TaskStatus.COMPLETED, linkedTask.getStatus());
        assertNotNull(linkedTask.getCompletionEvent());
        assertEquals(res.getId(), linkedTask.getCompletionEvent().getId());
    }

    @Test
    void amendRejectedWhenEventConfirmedOrReviewed() {
        targetEvent.setStatus(EventChainStatus.CONFIRMED);
        targetEvent.setReviewStatus(EventReviewStatus.APPROVED);
        assertEquals(EventReviewStatus.APPROVED, targetEvent.getReviewStatus());
        assertEquals(EventChainStatus.CONFIRMED, targetEvent.getStatus());

        AmendEventRequest req = amendRequest(AmendReason.WRONG_QUANTITY, "Sửa lại lượng nước");

        assertEquals(ErrorCode.EVENT_ALREADY_REVIEWED.getCode(),
                assertThrows(ConflictException.class, () -> facade.amend(50L, req)).getCode());
    }

    @Test
    void amendSucceedsRegardlessOfEventOrder() {
        targetEvent.setReviewStatus(EventReviewStatus.UNREVIEWED);
        targetEvent.setStatus(EventChainStatus.PENDING);
        targetEvent.setEventType(EventType.POLLINATION);
        batch.setStartDate(System.currentTimeMillis());

        AmendEventRequest req = new AmendEventRequest();
        req.setOccurredAt(Instant.now().minusSeconds(86_400).toString());
        req.setData(Map.of(
                "pollinationDate", Instant.now().minusSeconds(86_400).toString(),
                "method", "MANUAL",
                "flowerCount", 12
        ));
        req.setAmendReason(AmendReason.WRONG_TIME);
        req.setNotes("Đính chính thời điểm thụ phấn");

        EventResponse res = facade.amend(50L, req).getData();

        assertEquals(EventChainStatus.CONFIRMED.name(), res.getStatus());
        assertEquals(EventChainStatus.SUPERSEDED, targetEvent.getStatus());
    }

    @Test
    void amendRequiringNoteRejectsBlankNotes() {
        targetEvent.setReviewStatus(EventReviewStatus.UNREVIEWED);
        AmendEventRequest notDone = amendRequest(AmendReason.TASK_NOT_COMPLETED, "   ");
        AmendEventRequest poorQuality = amendRequest(AmendReason.POOR_QUALITY, null);

        assertThrows(UnprocessableEntityException.class, () -> facade.amend(50L, notDone));
        assertThrows(UnprocessableEntityException.class, () -> facade.amend(50L, poorQuality));
    }

    @Test
    void amendMetaEventOrSupersededOrLockedBatchIsRejected() {
        AmendEventRequest req = amendRequest(AmendReason.WRONG_QUANTITY, "note");

        targetEvent.setEventType(EventType.TASK_ASSIGNED);
        assertThrows(UnprocessableEntityException.class, () -> facade.amend(50L, req));

        targetEvent.setEventType(EventType.IRRIGATE);
        targetEvent.setStatus(EventChainStatus.SUPERSEDED);
        assertEquals(ErrorCode.EVENT_ALREADY_SUPERSEDED.getCode(),
                assertThrows(ConflictException.class, () -> facade.amend(50L, req)).getCode());

        targetEvent.setStatus(EventChainStatus.CONFIRMED);
        batch.applyStatus(BatchStatus.ACTIVE);
        assertEquals(ErrorCode.BATCH_LOCKED.getCode(),
                assertThrows(ConflictException.class, () -> facade.amend(50L, req)).getCode());
    }

    @Test
    void amendingTwiceSupersedesPriorAmendmentAndLeavesSingleConfirmed() {
        targetEvent.setRecordedBy(engineer);
        linkedTask.setCompletionEvent(null);

        EventResponse first = facade.amend(50L, amendRequest(AmendReason.WRONG_QUANTITY, "Lần 1")).getData();
        assertEquals(EventChainStatus.SUPERSEDED, targetEvent.getStatus());
        assertEquals(EventChainStatus.CONFIRMED.name(), first.getStatus());
        assertEquals(50L, first.getAmendsEventId());

        CultivationEvent pending = storedEvents.stream()
                .filter(e -> first.getId().equals(e.getId())).findFirst().orElseThrow();
        pending.setStatus(EventChainStatus.PENDING);
        pending.setReviewStatus(EventReviewStatus.UNREVIEWED);

        EventResponse second = facade.amend(50L, amendRequest(AmendReason.WRONG_TIME, "Lần 2")).getData();
        assertEquals(EventChainStatus.SUPERSEDED, targetEvent.getStatus());
        assertEquals(EventChainStatus.CONFIRMED.name(), second.getStatus());
        assertEquals(50L, second.getAmendsEventId());

        CultivationEvent firstAmendment = storedEvents.stream()
                .filter(e -> first.getId().equals(e.getId())).findFirst().orElseThrow();
        assertEquals(EventChainStatus.SUPERSEDED, firstAmendment.getStatus());
        assertEquals(1, storedEvents.stream().filter(e -> e.getStatus() == EventChainStatus.CONFIRMED).count());
    }

    private AmendEventRequest amendRequest(AmendReason reason, String notes) {
        AmendEventRequest req = new AmendEventRequest();
        req.setOccurredAt(Instant.now().minusSeconds(120).toString());
        req.setData(Map.of(
                "waterLiters", 15,
                "appliedAt", Instant.now().minusSeconds(120).toString()
        ));
        req.setAmendReason(reason);
        req.setNotes(notes);
        return req;
    }
}
