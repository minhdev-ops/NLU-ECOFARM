package jakarta.ecofarm_backend.modules.batch;

import jakarta.ecofarm_backend.common.dto.request.PageCriteria;
import jakarta.ecofarm_backend.common.enums.BatchEvent;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.QcRecordStatus;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.AuditLog;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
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
import jakarta.ecofarm_backend.infrastructure.service.GreenhouseService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.QcRecordCommand;
import jakarta.ecofarm_backend.infrastructure.service.QcRecordService;
import jakarta.ecofarm_backend.infrastructure.service.QcResult;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.infrastructure.service.VarietyService;
import jakarta.ecofarm_backend.infrastructure.service.impl.EventSchemaServiceImpl;
import jakarta.ecofarm_backend.infrastructure.service.impl.QcServiceImpl;
import jakarta.ecofarm_backend.modules.batch.dto.BatchDetailResponse;
import jakarta.ecofarm_backend.modules.batch.dto.CreateBatchRequest;
import jakarta.ecofarm_backend.modules.batch.dto.ReassignBatchEngineerRequest;
import jakarta.ecofarm_backend.modules.batch.dto.TransitionBatchStatusRequest;
import jakarta.ecofarm_backend.modules.batch.dto.UpdateBatchRequest;
import jakarta.ecofarm_backend.modules.batch.facade.impl.BatchFacadeImpl;
import jakarta.ecofarm_backend.modules.event.dto.CreateEventRequest;
import jakarta.ecofarm_backend.modules.event.facade.BatchTaskFacade;
import jakarta.ecofarm_backend.modules.event.facade.impl.EventFacadeImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Batch Engineer Ownership, Access Scoping & Admin Handover Tests")
class BatchEngineerOwnershipTest {

    private BatchFacadeImpl batchFacade;
    private EventFacadeImpl eventFacade;
    private QcServiceImpl qcService;

    private User admin;
    private User engineerA;
    private User engineerB;
    private User lockedEngineerC;
    private User farmer;
    private User qcUser;

    private Greenhouse greenhouse;
    private Variety variety;
    private Batch batch;

    private final AtomicReference<UserSecurityDetailsPrincipal> activePrincipal = new AtomicReference<>();
    private final List<AuditLog> persistedAuditLogs = new ArrayList<>();
    private final List<CultivationEvent> storedEvents = new ArrayList<>();
    private final AtomicReference<PageCriteria> lastCriteria = new AtomicReference<>();
    private final AtomicLong nextId = new AtomicLong(200L);
    private final AtomicInteger nextSeq = new AtomicInteger(0);

    @BeforeEach
    void setUp() {
        admin = user(1L, "Admin", "admin@ecofarm.local", true, RoleEnum.ADMIN);
        engineerA = user(10L, "Kỹ sư A", "engA@ecofarm.local", true, RoleEnum.ENGINEER);
        engineerB = user(20L, "Kỹ sư B", "engB@ecofarm.local", true, RoleEnum.ENGINEER);
        lockedEngineerC = user(30L, "Kỹ sư C (Khóa)", "engC@ecofarm.local", false, RoleEnum.ENGINEER);
        farmer = user(40L, "Nông dân D", "farmer@ecofarm.local", true, RoleEnum.FARMER);
        qcUser = user(50L, "QC E", "qc@ecofarm.local", true, RoleEnum.QUALITY_CONTROL);

        greenhouse = Greenhouse.builder().id(1L).code("GH-01").name("Nhà màng 1").build();
        variety = Variety.builder()
                .id(2L)
                .code("DL-01")
                .name("Dưa lưới Ichiba")
                .growthCycleDays(75)
                .minIsolationDays(14)
                .minBrix(new BigDecimal("14.0"))
                .maxBrix(new BigDecimal("17.0"))
                .minWeight(new BigDecimal("1.2"))
                .maxWeight(new BigDecimal("2.2"))
                .build();

        batch = Batch.builder()
                .id(100L)
                .batchCode("DL-GH1-141226")
                .greenhouse(greenhouse)
                .variety(variety)
                .createdBy(engineerA)
                .assignedEngineer(engineerA)
                .status(BatchStatus.DRAFT)
                .startDate(System.currentTimeMillis() - 86_400_000L * 20)
                .version(1L)
                .build();

        persistedAuditLogs.clear();
        storedEvents.clear();
        lastCriteria.set(null);

        Map<Long, User> users = Map.of(
                admin.getId(), admin,
                engineerA.getId(), engineerA,
                engineerB.getId(), engineerB,
                lockedEngineerC.getId(), lockedEngineerC,
                farmer.getId(), farmer,
                qcUser.getId(), qcUser
        );

        CurrentUserUtil currentUser = new CurrentUserUtil() {
            @Override
            public UserSecurityDetailsPrincipal get() {
                return activePrincipal.get();
            }
        };

        BatchService batchService = proxy(BatchService.class, (p, m, a) -> switch (m.getName()) {
            case "findPage" -> {
                lastCriteria.set((PageCriteria) a[0]);
                yield List.of(batch);
            }
            case "countBatches" -> {
                lastCriteria.set((PageCriteria) a[0]);
                yield 1L;
            }
            case "findById" -> Long.valueOf(100L).equals(a[0]) ? batch : null;
            case "existsByBatchCode" -> false;
            case "save" -> {
                Batch b = (Batch) a[0];
                if (b.getId() == null) {
                    inject(b, "id", 101L);
                }
                yield b;
            }
            case "isAssigned" -> Long.valueOf(40L).equals(a[1]);
            case "findAssignments" -> List.of();
            case "findPollinationDate" -> null;
            case "findPollinationDates" -> Map.of();
            case "countAssignmentsByBatchIds" -> Map.of(100L, 0L, 101L, 0L);
            case "countEvents" -> (long) storedEvents.size();
            default -> null;
        });

        UserService userService = proxy(UserService.class, (p, m, a) ->
                "findById".equals(m.getName()) ? Optional.ofNullable(users.get(a[0])) : Optional.empty());

        AuditLogService auditLogService = proxy(AuditLogService.class, (p, m, a) -> switch (m.getName()) {
            case "persist" -> {
                persistedAuditLogs.add((AuditLog) a[0]);
                yield null;
            }
            case "findByEntityAndEntityId" -> persistedAuditLogs;
            default -> null;
        });

        CultivationEventService eventService = proxy(CultivationEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findByBatchIdOrderBySeqAsc" -> storedEvents;
            case "findTopByBatchIdOrderBySeqDesc" -> storedEvents.isEmpty()
                    ? Optional.empty()
                    : Optional.of(storedEvents.get(storedEvents.size() - 1));
            case "save" -> {
                CultivationEvent ev = (CultivationEvent) a[0];
                if (ev.getId() == null) {
                    inject(ev, "id", nextId.getAndIncrement());
                    storedEvents.add(ev);
                }
                yield ev;
            }
            default -> null;
        });

        OutboxEventService outboxService = proxy(OutboxEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findNextSeqByBatchIdHash" -> nextSeq.incrementAndGet();
            case "persist" -> null;
            default -> 1;
        });

        batchFacade = new BatchFacadeImpl();
        inject(batchFacade, "batchService", batchService);
        inject(batchFacade, "greenhouseService", proxy(GreenhouseService.class, (p, m, a) -> greenhouse));
        inject(batchFacade, "varietyService", proxy(VarietyService.class, (p, m, a) -> variety));
        inject(batchFacade, "userService", userService);
        inject(batchFacade, "auditLogService", auditLogService);
        inject(batchFacade, "currentUser", currentUser);

        eventFacade = new EventFacadeImpl();
        inject(eventFacade, "batchService", batchService);
        inject(eventFacade, "cultivationEventService", eventService);
        inject(eventFacade, "outboxEventService", outboxService);
        inject(eventFacade, "eventSchemaService", new EventSchemaServiceImpl());
        inject(eventFacade, "userService", userService);
        inject(eventFacade, "currentUser", currentUser);
        inject(eventFacade, "batchTaskService", proxy(BatchTaskService.class, (p, m, a) ->
                "findByCompletionEventId".equals(m.getName()) ? Optional.empty() : List.of()));
        inject(eventFacade, "varietyService", proxy(VarietyService.class, (p, m, a) -> variety));

        qcService = new QcServiceImpl();
        inject(qcService, "userService", userService);
        inject(qcService, "batchService", batchService);
        inject(qcService, "qcRecordService", proxy(QcRecordService.class, (p, m, a) -> switch (m.getName()) {
            case "findByBatchId" -> List.of();
            case "countByBatchId" -> 0;
            case "persist" -> a[0];
            default -> null;
        }));
        inject(qcService, "cultivationEventService", eventService);
        inject(qcService, "auditLogService", auditLogService);
        inject(qcService, "outboxEventService", outboxService);
        inject(qcService, "besuClient", new BesuClient() {
            @Override public String sendTransaction(String data) { throw new IllegalStateException("offline"); }
            @Override public long getCurrentBlockNumber() throws IOException { return 0L; }
        });
        inject(qcService, "batchTaskFacade", proxy(BatchTaskFacade.class, (p, m, a) -> null));
    }

    private static User user(Long id, String name, String email, boolean active, RoleEnum... roles) {
        User u = User.builder()
                .id(id)
                .fullName(name)
                .email(email)
                .roles(java.util.Arrays.stream(roles).<Role>map(r -> Role.builder().roleName(r).build()).toList())
                .build();
        u.changeActive(active);
        return u;
    }

    private void actAs(User u) {
        Set<String> roleNames = u.getRoles().stream()
                .map(r -> r.getRoleName().name())
                .collect(java.util.stream.Collectors.toSet());
        activePrincipal.set(UserSecurityDetailsPrincipal.builder()
                .id(u.getId())
                .email(u.getEmail())
                .roles(roleNames)
                .build());
    }

    @Test
    @DisplayName("Tạo batch tự động gán cả createdBy và assignedEngineer là kỹ sư tạo")
    void createBatchSetsCreatorAsAssignedEngineer() {
        actAs(engineerA);
        CreateBatchRequest req = new CreateBatchRequest(1L, 2L, System.currentTimeMillis(), null, 200, "Tạo lô mới");

        BatchDetailResponse res = batchFacade.createBatch(req).getData();

        assertEquals(engineerA.getId(), res.getCreatedBy());
        assertEquals(engineerA.getFullName(), res.getCreatedByName());
        assertEquals(engineerA.getId(), res.getAssignedEngineerId());
        assertEquals(engineerA.getFullName(), res.getAssignedEngineerName());
        assertEquals(Boolean.TRUE, res.getAssignedEngineerActive());
    }

    @Test
    @DisplayName("GET danh sách batch: của ai người đó xem (ENGINEER lọc theo ownerEngineerId, FARMER lọc theo mineUserId, ADMIN xem tất cả)")
    void getBatchesScopesByRoleOwnership() {
        // 1. Engineer A chỉ thấy batch của Engineer A
        actAs(engineerA);
        batchFacade.findBatchesByCriteria(new PageCriteria());
        assertEquals(engineerA.getId(), lastCriteria.get().getOwnerEngineerId());
        assertNull(lastCriteria.get().getMineUserId());

        // 2. Engineer B chỉ thấy batch của Engineer B
        actAs(engineerB);
        batchFacade.countBatches(new PageCriteria());
        assertEquals(engineerB.getId(), lastCriteria.get().getOwnerEngineerId());
        assertNull(lastCriteria.get().getMineUserId());

        // 3. Farmer (dù không truyền mine=true) chỉ thấy batch được phân công
        actAs(farmer);
        batchFacade.findBatchesByCriteria(new PageCriteria());
        assertEquals(farmer.getId(), lastCriteria.get().getMineUserId());
        assertNull(lastCriteria.get().getOwnerEngineerId());

        // 4. Admin xem tất cả
        actAs(admin);
        batchFacade.findBatchesByCriteria(new PageCriteria());
        assertNull(lastCriteria.get().getOwnerEngineerId());
        assertNull(lastCriteria.get().getMineUserId());

        // 5. QC xem tất cả
        actAs(qcUser);
        batchFacade.findBatchesByCriteria(new PageCriteria());
        assertNull(lastCriteria.get().getOwnerEngineerId());
        assertNull(lastCriteria.get().getMineUserId());
    }

    @Test
    @DisplayName("Kỹ sư khác không được xem chi tiết, lịch sử, sửa, chuyển trạng thái, ghi sự kiện hoặc QC batch không thuộc mình")
    void otherEngineerCannotViewOrModifyUnownedBatch() {
        actAs(engineerB);

        assertEquals(ErrorCode.BATCH_NOT_ASSIGNED.getCode(),
                assertThrows(PermissionDeniedException.class, () -> batchFacade.findBatchDetail(100L)).getCode());
        assertEquals(ErrorCode.BATCH_NOT_ASSIGNED.getCode(),
                assertThrows(PermissionDeniedException.class, () -> batchFacade.findHistory(100L)).getCode());
        assertEquals(ErrorCode.BATCH_NOT_ASSIGNED.getCode(),
                assertThrows(PermissionDeniedException.class, () -> batchFacade.updateBatch(100L, new UpdateBatchRequest())).getCode());
        assertEquals(ErrorCode.BATCH_NOT_ASSIGNED.getCode(),
                assertThrows(PermissionDeniedException.class, () -> batchFacade.transitionStatus(100L, new TransitionBatchStatusRequest(BatchEvent.SEED, null))).getCode());

        CreateEventRequest noteReq = new CreateEventRequest();
        noteReq.setEventType(EventType.NOTE);
        noteReq.setData(Map.of("text", "Thử ghi trộm"));
        assertEquals(ErrorCode.BATCH_NOT_ASSIGNED.getCode(),
                assertThrows(PermissionDeniedException.class, () -> eventFacade.createEvent(100L, noteReq)).getCode());

        batch.applyStatus(BatchStatus.QUARANTINE);
        QcRecordCommand qcCmd = new QcRecordCommand(
                100L, List.of(15.0, 15.0, 15.0, 15.0, 15.0), List.of(1.5, 1.5, 1.5, 1.5, 1.5),
                true, null, System.currentTimeMillis(), "QC", null, engineerB.getId(), "127.0.0.1"
        );
        assertEquals(ErrorCode.BATCH_NOT_ASSIGNED.getCode(),
                assertThrows(PermissionDeniedException.class, () -> qcService.recordQc(qcCmd)).getCode());
    }

    @Test
    @DisplayName("Khi kỹ sư cũ bị khóa, Admin gán kỹ sư mới thay thế: giữ nguyên lịch sử kỹ sư cũ, chuyển quyền truy cập sang kỹ sư mới")
    void adminReassignsLockedEngineerBatchPreservingOldWorkAndTransferringAccess() {
        // 1. Kỹ sư A ghi nhận sự kiện và audit log trước khi bị khóa
        actAs(engineerA);
        CreateEventRequest sowReq = new CreateEventRequest();
        sowReq.setEventType(EventType.SOWING);
        sowReq.setData(Map.of("varietyId", 2L, "sowDate", "2026-11-20", "seedLot", "LOT-A", "quantity", 300));
        eventFacade.createEvent(100L, sowReq);
        assertEquals(1, storedEvents.size());
        assertEquals(engineerA.getId(), storedEvents.get(0).getRecordedBy().getId());

        // 2. Tài khoản kỹ sư A bị khóa
        engineerA.changeActive(false);

        // 3. Admin chuyển giao batch cho kỹ sư B
        actAs(admin);
        ReassignBatchEngineerRequest reassignReq = new ReassignBatchEngineerRequest(
                engineerB.getId(), "Kỹ sư A bị khóa tài khoản, bàn giao cho Kỹ sư B", 1L
        );
        BatchDetailResponse detail = batchFacade.reassignEngineer(100L, reassignReq).getData();

        // 4. Kiểm tra: createdBy & lịch sử cũ của Kỹ sư A vẫn giữ nguyên 100%
        assertEquals(engineerA.getId(), detail.getCreatedBy());
        assertEquals(engineerA.getFullName(), detail.getCreatedByName());
        assertEquals(engineerA.getId(), storedEvents.get(0).getRecordedBy().getId());
        assertEquals(engineerA.getId(), batch.getCreatedBy().getId());

        // 5. Quyền phụ trách hiện tại đã chuyển sang Kỹ sư B + ghi AuditLog bàn giao
        assertEquals(engineerB.getId(), detail.getAssignedEngineerId());
        assertEquals(engineerB.getFullName(), detail.getAssignedEngineerName());
        assertEquals(Boolean.TRUE, detail.getAssignedEngineerActive());
        assertTrue(persistedAuditLogs.stream().anyMatch(log ->
                "BATCH_REASSIGN_ENGINEER".equals(log.getAction())
                        && log.getChanges().contains("\"previousEngineerId\":10")
                        && log.getChanges().contains("\"newEngineerId\":20")));

        // 6. Kỹ sư B giờ có toàn quyền xem (gồm cả việc làm cũ của A), thao tác và QC lô này
        actAs(engineerB);
        BatchDetailResponse viewedByB = batchFacade.findBatchDetail(100L).getData();
        assertEquals(engineerA.getId(), viewedByB.getCreatedBy());
        assertEquals(engineerB.getId(), viewedByB.getAssignedEngineerId());

        batch.applyStatus(BatchStatus.QUARANTINE);
        storedEvents.add(CultivationEvent.builder()
                .eventType(EventType.POLLINATION_ISOLATION)
                .status(EventChainStatus.CONFIRMED)
                .reviewStatus(EventReviewStatus.APPROVED)
                .recordedBy(engineerA)
                .recordedAt(System.currentTimeMillis() - 16 * 86_400_000L)
                .build());
        QcResult qcRes = qcService.recordQc(new QcRecordCommand(
                100L, List.of(15.0, 15.2, 15.1, 15.3, 15.0), List.of(1.5, 1.6, 1.5, 1.7, 1.6),
                true, null, System.currentTimeMillis(), "Kỹ sư B kiểm định tiếp", null, engineerB.getId(), "127.0.0.1"
        ));
        assertEquals(QcRecordStatus.QC_PASSED, qcRes.record().getStatus());

        // 7. Kỹ sư A (dù mở khóa lại) không còn quyền truy cập hay sửa batch đã bàn giao nữa
        engineerA.changeActive(true);
        actAs(engineerA);
        assertEquals(ErrorCode.BATCH_NOT_ASSIGNED.getCode(),
                assertThrows(PermissionDeniedException.class, () -> batchFacade.findBatchDetail(100L)).getCode());
        assertEquals(ErrorCode.BATCH_NOT_ASSIGNED.getCode(),
                assertThrows(PermissionDeniedException.class, () -> batchFacade.updateBatch(100L, new UpdateBatchRequest())).getCode());
    }

    @Test
    @DisplayName("API gán kỹ sư mới từ chối người không phải ADMIN, hoặc người được gán bị khóa / không phải ENGINEER")
    void reassignEngineerValidatesAdminCallerAndTargetEngineer() {
        // Không phải ADMIN -> bị từ chối
        actAs(engineerB);
        ReassignBatchEngineerRequest validTarget = new ReassignBatchEngineerRequest(engineerB.getId(), "test", null);
        assertEquals(ErrorCode.PERMISSION_DENIED.getCode(),
                assertThrows(PermissionDeniedException.class, () -> batchFacade.reassignEngineer(100L, validTarget)).getCode());

        // ADMIN gán kỹ sư đang bị khóa -> lỗi WORKER_INVALID_ROLE
        actAs(admin);
        ReassignBatchEngineerRequest lockedTarget = new ReassignBatchEngineerRequest(lockedEngineerC.getId(), "test", null);
        assertEquals(ErrorCode.WORKER_INVALID_ROLE.getCode(),
                assertThrows(ConflictException.class, () -> batchFacade.reassignEngineer(100L, lockedTarget)).getCode());

        // ADMIN gán FARMER (không có role ENGINEER) -> lỗi WORKER_INVALID_ROLE
        ReassignBatchEngineerRequest farmerTarget = new ReassignBatchEngineerRequest(farmer.getId(), "test", null);
        assertEquals(ErrorCode.WORKER_INVALID_ROLE.getCode(),
                assertThrows(ConflictException.class, () -> batchFacade.reassignEngineer(100L, farmerTarget)).getCode());
    }
}
