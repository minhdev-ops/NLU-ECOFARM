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
import jakarta.ecofarm_backend.infrastructure.service.VarietyService;
import jakarta.ecofarm_backend.infrastructure.service.impl.EventSchemaServiceImpl;
import jakarta.ecofarm_backend.modules.batch.dto.BatchDetailResponse;
import jakarta.ecofarm_backend.modules.batch.dto.TransitionBatchStatusRequest;
import jakarta.ecofarm_backend.modules.event.dto.BatchTaskResponse;
import jakarta.ecofarm_backend.modules.event.dto.CompleteTaskRequest;
import jakarta.ecofarm_backend.modules.event.dto.CreateEventRequest;
import jakarta.ecofarm_backend.modules.event.dto.CreateTaskRequest;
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
    private BatchTaskFacadeImpl batchTaskFacade;
    private BatchService batchService;
    private Batch batch;
    private BatchTask task;
    private User engineer;
    private User farmer;
    private User qcUser;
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
                .isActive(true)
                .roles(List.of(Role.builder().roleName(RoleEnum.ENGINEER).build()))
                .build();
        farmer = User.builder()
                .id(20L)
                .email("farmer@ecofarm.local")
                .fullName("Farmer")
                .isActive(true)
                .roles(List.of(Role.builder().roleName(RoleEnum.FARMER).build()))
                .build();
        qcUser = User.builder()
                .id(30L)
                .email("qc@ecofarm.local")
                .fullName("QC")
                .isActive(true)
                .roles(List.of(Role.builder().roleName(RoleEnum.QUALITY_CONTROL).build()))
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
        unreviewedEvent = null;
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
        UserService userService = proxy(UserService.class, (p, m, a) -> {
            if (!"findById".equals(m.getName())) return Optional.empty();
            Long uid = (Long) a[0];
            if (Long.valueOf(10L).equals(uid)) return Optional.of(engineer);
            if (Long.valueOf(20L).equals(uid)) return Optional.of(farmer);
            if (Long.valueOf(30L).equals(uid)) return Optional.of(qcUser);
            return Optional.empty();
        });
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
        BatchTaskService batchTaskService = proxy(BatchTaskService.class, (p, m, a) -> switch (m.getName()) {
            case "findByCompletionEventId" -> Optional.empty();
            case "existsByCompletionEventId" -> false;
            case "findByBatchAndStatus" -> List.of();
            case "findById" -> Optional.of(task);
            case "save" -> {
                BatchTask t = (BatchTask) a[0];
                if (t.getId() == null) inject(t, "id", (long) (savedTasks.size() + 1));
                savedTasks.add(t);
                yield t;
            }
            default -> List.of();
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
        inject(eventFacade, "batchTaskService", batchTaskService);
        inject(eventFacade, "varietyService", proxy(VarietyService.class, (p, m, a) -> m.getName().equals("findById") && Long.valueOf(2L).equals(a[0]) ? variety : null));

        batchTaskFacade = new BatchTaskFacadeImpl();
        inject(batchTaskFacade, "batchTaskService", batchTaskService);
        inject(batchTaskFacade, "batchService", batchService);
        inject(batchTaskFacade, "userService", userService);
        inject(batchTaskFacade, "cultivationEventService", eventService);
        inject(batchTaskFacade, "eventFacade", eventFacade);
        inject(batchTaskFacade, "currentUser", currentUser);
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

        batchTaskFacade.completeTask(200L, req);

        assertEquals(TaskStatus.COMPLETED, task.getStatus());
        assertEquals(BatchStatus.SEEDED, batch.getStatus());
    }

    @Test
    void approvingEventCreatesTaskAndAdvancesBatchStage() {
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

    @Test
    void fruitSelectionAdvancesToFruitGrowingAndAllowsNettingNext() {
        batch.applyStatus(BatchStatus.POLLINATED);

        CreateEventRequest fruitReq = new CreateEventRequest();
        fruitReq.setEventType(EventType.FRUIT_SELECTION);
        fruitReq.setData(Map.of("selectedCount", 12, "rejectedCount", 3, "completedAt", "2026-01-25T08:00"));
        eventFacade.createEvent(100L, fruitReq);

        assertEquals(BatchStatus.FRUIT_GROWING, batch.getStatus());

        CreateEventRequest nettingReq = new CreateEventRequest();
        nettingReq.setEventType(EventType.NETTING);
        nettingReq.setData(Map.of("nettingType", "Luoi min", "completedAt", "2026-01-28T08:00"));
        eventFacade.createEvent(100L, nettingReq);

        assertEquals(BatchStatus.NETTING, batch.getStatus());
    }

    @Test
    void sprayPesticideAllowedDuringCultivationAndBlockedInDraftAndQuarantine() {
        CreateEventRequest sprayReq = new CreateEventRequest();
        sprayReq.setEventType(EventType.SPRAY_PESTICIDE);
        sprayReq.setData(Map.of("pesticideName", "Bio Neem", "dosage", 50, "unit", "ml", "appliedAt", "2026-01-12T08:00"));

        batch.applyStatus(BatchStatus.DRAFT);
        assertThrows(UnprocessableEntityException.class, () -> eventFacade.createEvent(100L, sprayReq));

        batch.applyStatus(BatchStatus.SEEDED);
        EventResponse okRes = eventFacade.createEvent(100L, sprayReq).getData();
        assertEquals(EventType.SPRAY_PESTICIDE.name(), okRes.getEventType());
        assertEquals(BatchStatus.SEEDED, batch.getStatus());

        batch.applyStatus(BatchStatus.SWEETENING);
        assertDoesNotThrow(() -> eventFacade.createEvent(100L, sprayReq));

        batch.applyStatus(BatchStatus.QUARANTINE);
        assertThrows(UnprocessableEntityException.class, () -> eventFacade.createEvent(100L, sprayReq));
    }

    @Test
    void createTaskValidatesStageForFarmerAndQcTasks() {
        batch.applyStatus(BatchStatus.DRAFT);
        assertThrows(UnprocessableEntityException.class,
                () -> batchTaskFacade.createTask(100L, taskReq(20L, EventType.POLLINATION)));
        assertThrows(UnprocessableEntityException.class,
                () -> batchTaskFacade.createTask(100L, taskReq(20L, EventType.SPRAY_PESTICIDE)));
        assertThrows(UnprocessableEntityException.class,
                () -> batchTaskFacade.createTask(100L, taskReq(30L, EventType.START_SAMPLE_TESTING)));

        BatchTaskResponse sowingTask = batchTaskFacade.createTask(100L, taskReq(20L, EventType.SOWING)).getData();
        assertEquals(EventType.SOWING.name(), sowingTask.getTaskType());
        assertEquals(TaskStatus.ASSIGNED.name(), sowingTask.getStatus());

        batch.applyStatus(BatchStatus.FRUIT_GROWING);
        assertDoesNotThrow(() -> batchTaskFacade.createTask(100L, taskReq(20L, EventType.IRRIGATE)));
        assertDoesNotThrow(() -> batchTaskFacade.createTask(100L, taskReq(20L, EventType.FERTILIZE_IRRIGATE)));
        assertDoesNotThrow(() -> batchTaskFacade.createTask(100L, taskReq(20L, EventType.SPRAY_PESTICIDE)));
        assertDoesNotThrow(() -> batchTaskFacade.createTask(100L, taskReq(20L, EventType.NETTING)));
        assertThrows(UnprocessableEntityException.class,
                () -> batchTaskFacade.createTask(100L, taskReq(20L, EventType.VINE_TRAINING)));

        batch.applyStatus(BatchStatus.QUARANTINE);
        assertThrows(UnprocessableEntityException.class,
                () -> batchTaskFacade.createTask(100L, taskReq(20L, EventType.SPRAY_PESTICIDE)));
        assertThrows(UnprocessableEntityException.class,
                () -> batchTaskFacade.createTask(100L, taskReq(30L, EventType.HARVEST)));
        assertDoesNotThrow(() -> batchTaskFacade.createTask(100L, taskReq(30L, EventType.START_SAMPLE_TESTING)));

        batch.applyStatus(BatchStatus.SAMPLE_TESTING);
        assertDoesNotThrow(() -> batchTaskFacade.createTask(100L, taskReq(30L, EventType.START_SAMPLE_TESTING)));
    }

    private CreateTaskRequest taskReq(Long workerId, EventType type) {
        CreateTaskRequest req = new CreateTaskRequest();
        req.setWorkerId(workerId);
        req.setTaskType(type);
        return req;
    }
}