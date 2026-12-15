package jakarta.ecofarm_backend.modules.batch.facade.impl;

import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.enums.BatchEvent;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.enums.TaskStatus;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.UnprocessableEntityException;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.BatchTask;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Greenhouse;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Role;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Variety;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.AuditLogService;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.BatchTaskService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.infrastructure.service.impl.EventSchemaServiceImpl;
import jakarta.ecofarm_backend.modules.batch.dto.BatchDetailResponse;
import jakarta.ecofarm_backend.modules.batch.dto.TransitionBatchStatusRequest;
import jakarta.ecofarm_backend.modules.event.dto.CompleteTaskRequest;
import jakarta.ecofarm_backend.modules.event.dto.CreateEventRequest;
import jakarta.ecofarm_backend.modules.event.dto.EventResponse;
import jakarta.ecofarm_backend.modules.event.facade.impl.BatchTaskFacadeImpl;
import jakarta.ecofarm_backend.modules.event.facade.impl.EventFacadeImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class BatchStatusTransitionTest {
    private BatchFacadeImpl batchFacade;
    private EventFacadeImpl eventFacade;
    private BatchTaskFacadeImpl taskFacade;
    private BatchService batchService;
    private Batch batch;
    private BatchTask task;
    private User engineer;
    private CultivationEvent unreviewedEvent;
    private final List<OutboxEvent> outboxEvents = new ArrayList<>();
    private final List<BatchTask> savedTasks = new ArrayList<>();

    @BeforeEach
    void setUp() {
        Greenhouse gh = Greenhouse.builder().id(1L).name("GH-01").build();
        Variety variety = Variety.builder().id(2L).name("TL3").growthCycleDays(35).build();
        engineer = User.builder()
                .id(10L)
                .email("eng@ecofarm.local")
                .fullName("Engineer")
                .roles(List.of(Role.builder().roleName(RoleEnum.ENGINEER).build()))
                .build();
        batch = Batch.builder()
                .id(100L)
                .batchCode("DL-GH1-010126")
                .greenhouse(gh)
                .variety(variety)
                .createdBy(engineer)
                .assignedEngineer(engineer)
                .status(BatchStatus.DRAFT)
                .startDate(System.currentTimeMillis() - 86_400_000L * 5)
                .build();
        task = BatchTask.builder()
                .id(200L)
                .batch(batch)
                .taskType(EventType.SOWING)
                .worker(engineer)
                .status(TaskStatus.ASSIGNED)
                .build();
        outboxEvents.clear();
        savedTasks.clear();

        batchService = proxy(BatchService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> batch;
            case "save" -> a[0];
            case "isAssigned" -> true;
            case "findAssignments", "findPollinationDate" -> m.getName().equals("findAssignments") ? List.of() : null;
            case "countAssignmentsByBatchIds" -> Map.of(100L, 0L);
            case "countEvents" -> 0L;
            default -> throw new AssertionError("Unexpected BatchService: " + m.getName());
        });
        UserService userService = proxy(UserService.class, (p, m, a) ->
                "findById".equals(m.getName()) ? Optional.of(engineer) : Optional.empty());
        CultivationEventService eventService = proxy(CultivationEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> Optional.ofNullable(unreviewedEvent)
                    .filter(ev -> ev.getId().equals(a[0]));
            case "findTopByBatchIdOrderBySeqDesc" -> Optional.empty();
            case "save" -> {
                CultivationEvent ev = (CultivationEvent) a[0];
                if (ev.getId() == null) inject(ev, "id", 55L);
                yield ev;
            }
            default -> throw new AssertionError("Unexpected CultivationEventService: " + m.getName());
        });
        OutboxEventService outboxService = proxy(OutboxEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findNextSeqByBatchIdHash" -> 1;
            case "persist" -> { outboxEvents.add((OutboxEvent) a[0]); yield null; }
            default -> null;
        });
        CurrentUserUtil currentUser = new CurrentUserUtil() {
            @Override
            public UserSecurityDetailsPrincipal get() {
                return UserSecurityDetailsPrincipal.builder()
                        .id(10L)
                        .email("eng@ecofarm.local")
                        .roles(Set.of("ENGINEER"))
                        .build();
            }
        };

        batchFacade = new BatchFacadeImpl();
        inject(batchFacade, "batchService", batchService);
        inject(batchFacade, "userService", userService);
        inject(batchFacade, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));
        inject(batchFacade, "currentUser", currentUser);

        BatchTaskService taskService = proxy(BatchTaskService.class, (p, m, a) -> switch (m.getName()) {
            case "findByCompletionEventId" -> Optional.empty();
            case "existsByCompletionEventId" -> false;
            case "findByBatchAndStatus" -> List.of();
            case "findById" -> Optional.of(task);
            case "save" -> { savedTasks.add((BatchTask) a[0]); yield a[0]; }
            default -> throw new AssertionError("Unexpected BatchTaskService: " + m.getName());
        });

        eventFacade = new EventFacadeImpl();
        inject(eventFacade, "batchService", batchService);
        inject(eventFacade, "cultivationEventService", eventService);
        inject(eventFacade, "outboxEventService", outboxService);
        inject(eventFacade, "eventSchemaService", new EventSchemaServiceImpl());
        inject(eventFacade, "userService", userService);
        inject(eventFacade, "currentUser", currentUser);
        inject(eventFacade, "batchTaskService", taskService);

        taskFacade = new BatchTaskFacadeImpl();
        inject(taskFacade, "batchTaskService", taskService);
        inject(taskFacade, "eventFacade", eventFacade);
        inject(taskFacade, "currentUser", currentUser);
    }

    @Test
    void manualTransitionAdvancesSequentiallyAndRejectsSkippingStages() {
        BaseResponse<BatchDetailResponse> res = batchFacade.transitionStatus(
                100L, new TransitionBatchStatusRequest(BatchEvent.SEED, "Bat dau gieo"));
        assertEquals("SEEDED", res.getData().getStatus());
        assertTrue(res.getData().getAllowedNextEvents().contains("REACH_TWO_LEAVES"));

        ConflictException skipEx = assertThrows(ConflictException.class, () -> batchFacade.transitionStatus(
                100L, new TransitionBatchStatusRequest(BatchEvent.POLLINATE, null)));
        assertEquals(ErrorCode.EVENT_ORDER_INVALID.getCode(), skipEx.getCode());
    }

    @Test
    void sowingEventAdvancesDraftToSeededWithPrivateOutbox() {
        CreateEventRequest req = new CreateEventRequest();
        req.setEventType(EventType.SOWING);
        req.setData(Map.of("varietyId", 2L, "sowDate", "2026-01-01", "seedLot", "LOT-1", "quantity", 500));

        BaseResponse<EventResponse> res = eventFacade.createEvent(100L, req);
        assertEquals(BatchStatus.SEEDED, batch.getStatus());
        assertEquals(EventType.SOWING.name(), res.getData().getEventType());
        assertEquals(1, outboxEvents.size());
        assertEquals(OutboxTarget.PRIVATE, outboxEvents.get(0).getTargetChain());
    }

    @Test
    void pollinationRejectedBeforeFlowerSelectionAndAdvancesWhenReady() {
        batch.applyStatus(BatchStatus.SEEDED);
        CreateEventRequest pollReq = new CreateEventRequest();
        pollReq.setEventType(EventType.POLLINATION);
        pollReq.setData(Map.of("pollinationDate", "2026-01-20T08:00", "method", "manual", "flowerCount", 300));

        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class,
                () -> eventFacade.createEvent(100L, pollReq));
        assertEquals(ErrorCode.EVENT_ORDER_INVALID.getCode(), ex.getCode());

        batch.applyStatus(BatchStatus.FLOWER_SELECTION);
        eventFacade.createEvent(100L, pollReq);
        assertEquals(BatchStatus.POLLINATED, batch.getStatus());
        assertNotNull(batch.getExpectedHarvestDate());
    }

    @Test
    void pollinationCanBeRedoneWhileBatchIsPollinated() {
        batch.applyStatus(BatchStatus.POLLINATED);
        CreateEventRequest pollReq = new CreateEventRequest();
        pollReq.setEventType(EventType.POLLINATION);
        pollReq.setData(Map.of("pollinationDate", "2026-01-20T08:00", "method", "manual", "flowerCount", 300));

        BaseResponse<EventResponse> res = eventFacade.createEvent(100L, pollReq);

        assertEquals(EventType.POLLINATION.name(), res.getData().getEventType());
        assertEquals(BatchStatus.POLLINATED, batch.getStatus());
    }

    @Test
    void completingTaskAdvancesBatchStage() {
        CompleteTaskRequest req = new CompleteTaskRequest();
        req.setOccurredAt(java.time.Instant.now().minusSeconds(60).toString());
        req.setData(Map.of("varietyId", 2L, "sowDate", "2026-01-01", "seedLot", "LOT-1", "quantity", 500));

        taskFacade.completeTask(200L, req);

        assertEquals(TaskStatus.COMPLETED, task.getStatus());
        assertEquals(BatchStatus.SEEDED, batch.getStatus());
    }

    @Test
    void approvingEventCreatesTaskAndAdvancesBatchStage() {
        User farmer = User.builder().id(20L).email("farmer@ecofarm.local")
                .roles(List.of(Role.builder().roleName(RoleEnum.FARMER).build())).build();
        unreviewedEvent = CultivationEvent.builder()
                .id(300L)
                .batch(batch)
                .eventType(EventType.SOWING)
                .status(EventChainStatus.PENDING)
                .reviewStatus(EventReviewStatus.UNREVIEWED)
                .recordedBy(farmer)
                .recordedAt(System.currentTimeMillis() - 60_000L)
                .eventData("{\"occurredAt\":" + (System.currentTimeMillis() - 60_000L) + ",\"data\":{}}")
                .build();

        eventFacade.approve(300L);

        assertEquals(EventReviewStatus.APPROVED, unreviewedEvent.getReviewStatus());
        assertEquals(BatchStatus.SEEDED, batch.getStatus());
        assertEquals(1, savedTasks.size());
        BatchTask completed = savedTasks.get(0);
        assertEquals(TaskStatus.COMPLETED, completed.getStatus());
        assertEquals(EventType.SOWING, completed.getTaskType());
        assertEquals(farmer, completed.getWorker());
    }
}
