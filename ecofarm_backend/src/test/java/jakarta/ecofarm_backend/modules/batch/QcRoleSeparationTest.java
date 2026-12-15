package jakarta.ecofarm_backend.modules.batch;

import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.QcRecordStatus;
import jakarta.ecofarm_backend.common.enums.ReviewAction;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.common.exception.UnprocessableEntityException;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.BatchTask;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Role;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.AuditLogService;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.BatchTaskService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.HarvestCommand;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.QcRecordCommand;
import jakarta.ecofarm_backend.infrastructure.service.QcRecordService;
import jakarta.ecofarm_backend.infrastructure.service.QcResult;
import jakarta.ecofarm_backend.infrastructure.service.QcReviewCommand;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.infrastructure.service.impl.QcServiceImpl;
import jakarta.ecofarm_backend.modules.event.dto.CreateTaskRequest;
import jakarta.ecofarm_backend.modules.event.facade.BatchTaskFacade;
import jakarta.ecofarm_backend.modules.event.facade.EventFacade;
import jakarta.ecofarm_backend.modules.event.facade.impl.BatchTaskFacadeImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class QcRoleSeparationTest {

    private static final List<Double> BRIX = List.of(13.5, 14.0, 14.2, 13.8, 14.5);
    private static final List<Double> WEIGHT = List.of(1.4, 1.5, 1.6, 1.4, 1.5);

    private QcServiceImpl qcService;
    private BatchTaskFacadeImpl taskFacade;
    private Batch batch;
    private User engineer;
    private User qcUser;
    private final AtomicReference<UserSecurityDetailsPrincipal> principal = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        engineer = user(10L, RoleEnum.ENGINEER);
        qcUser = user(20L, RoleEnum.QUALITY_CONTROL);
        batch = Batch.builder().id(1L).batchCode("DL-ROLE").status(BatchStatus.QUARANTINE)
                .assignedEngineer(engineer).build();

        principal.set(UserSecurityDetailsPrincipal.builder()
                .id(engineer.getId()).email(engineer.getEmail()).roles(Set.of("ENGINEER")).build());

        qcService = new QcServiceImpl();
        inject(qcService, "userService", proxy(UserService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> Optional.ofNullable(userById((Long) a[0]));
            default -> unexpected(m.getName());
        }));
        inject(qcService, "batchService", proxy(BatchService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> batch;
            case "save" -> batch;
            case "isAssigned" -> true;
            default -> unexpected(m.getName());
        }));
        inject(qcService, "qcRecordService", proxy(QcRecordService.class, (p, m, a) -> switch (m.getName()) {
            case "findLatestByBatchId", "merge" -> null;
            case "findByBatchId" -> List.of();
            case "countByBatchId" -> 0;
            case "persist" -> a[0];
            default -> unexpected(m.getName());
        }));
        inject(qcService, "cultivationEventService", proxy(CultivationEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findByBatchIdOrderBySeqAsc" -> List.of();
            case "findTopByBatchIdOrderBySeqDesc" -> Optional.empty();
            case "save" -> a[0];
            default -> unexpected(m.getName());
        }));
        inject(qcService, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));
        inject(qcService, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findNextSeqByBatchIdHash" -> 1;
            default -> null;
        }));
        inject(qcService, "besuClient", new FailingBesuClient());
        inject(qcService, "batchTaskFacade", proxy(BatchTaskFacade.class, (p, m, a) -> null));

        taskFacade = new BatchTaskFacadeImpl();
        inject(taskFacade, "currentUser", new CurrentUserUtil() {
            @Override
            public UserSecurityDetailsPrincipal get() {
                return principal.get();
            }
        });
        inject(taskFacade, "userService", proxy(UserService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> Optional.ofNullable(userById((Long) a[0]));
            default -> unexpected(m.getName());
        }));
        inject(taskFacade, "batchService", proxy(BatchService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> batch;
            case "isAssigned" -> true;
            default -> unexpected(m.getName());
        }));
        inject(taskFacade, "batchTaskService", proxy(BatchTaskService.class, (p, m, a) -> switch (m.getName()) {
            case "save" -> {
                BatchTask t = (BatchTask) a[0];
                if (t.getId() == null) {
                    inject(t, "id", 99L);
                }
                yield t;
            }
            default -> unexpected(m.getName());
        }));
        inject(taskFacade, "eventFacade", proxy(EventFacade.class, (p, m, a) -> switch (m.getName()) {
            case "record" -> CultivationEvent.builder().id(77L).batch(batch).eventType(EventType.TASK_ASSIGNED).build();
            default -> unexpected(m.getName());
        }));
        inject(taskFacade, "cultivationEventService", proxy(CultivationEventService.class, (p, m, a) -> a[0]));
    }

    private User userById(Long id) {
        return id.equals(engineer.getId()) ? engineer : id.equals(qcUser.getId()) ? qcUser : null;
    }

    private static User user(Long id, RoleEnum... roles) {
        return User.builder().id(id).email("u" + id + "@ecofarm.local")
                .roles(java.util.Arrays.stream(roles)
                        .<Role>map(r -> Role.builder().roleName(r).build()).toList())
                .build();
    }

    private static void actAs(UserSecurityDetailsPrincipal p, AtomicReference<UserSecurityDetailsPrincipal> holder) {
        holder.set(p);
    }

    private QcRecordCommand qcCommand(Long actorId, Boolean passed) {
        return new QcRecordCommand(batch.getId(), BRIX, WEIGHT, passed, null,
                System.currentTimeMillis(), "ok", null, actorId, "127.0.0.1");
    }

    private UserSecurityDetailsPrincipal principalOf(User u) {
        return UserSecurityDetailsPrincipal.builder()
                .id(u.getId()).email(u.getEmail())
                .roles(Set.copyOf(u.getRoles().stream().map(Role::getRoleName)
                        .map(Enum::name).toList())).build();
    }

    private static Object unexpected(String method) {
        throw new AssertionError("Unexpected service call: " + method);
    }

    private static final class FailingBesuClient extends BesuClient {
        @Override public String sendTransaction(String data) { throw new IllegalStateException("no chain in unit test"); }
        @Override public long getCurrentBlockNumber() throws IOException { return 0L; }
    }

    @Test
    void qcCanRecordMeasurementsWithoutDecision() {
        actAs(principalOf(qcUser), principal);
        QcResult result = qcService.recordQc(qcCommand(qcUser.getId(), null));
        assertNotNull(result);
        assertEquals(BatchStatus.SAMPLE_TESTING, batch.getStatus());
    }

    @Test
    void qcCannotSetPassedTrue() {
        actAs(principalOf(qcUser), principal);
        PermissionDeniedException ex = assertThrows(PermissionDeniedException.class,
                () -> qcService.recordQc(qcCommand(qcUser.getId(), true)));
        assertEquals(ErrorCode.PERMISSION_DENIED.getCode(), ex.getCode());
        assertEquals("QUALITY_CONTROL không được phép quyết định đạt/không đạt QC, chỉ ghi nhận số liệu đo đạc.",
                ex.getMessage());
    }

    @Test
    void qcCannotSetPassedFalse() {
        actAs(principalOf(qcUser), principal);
        assertThrows(PermissionDeniedException.class,
                () -> qcService.recordQc(qcCommand(qcUser.getId(), false)));
    }

    @Test
    void qcCannotReviewQc() {
        actAs(principalOf(qcUser), principal);
        PermissionDeniedException ex = assertThrows(PermissionDeniedException.class,
                () -> qcService.reviewQc(new QcReviewCommand(batch.getId(), ReviewAction.APPROVE,
                        "hop le", qcUser.getId(), "127.0.0.1")));
        assertEquals(ErrorCode.PERMISSION_DENIED.getCode(), ex.getCode());
    }

    @Test
    void qcCannotHarvest() {
        batch.applyStatus(BatchStatus.SAMPLE_TESTING);
        actAs(principalOf(qcUser), principal);
        assertThrows(PermissionDeniedException.class,
                () -> qcService.harvestBatch(new HarvestCommand(batch.getId(),
                        System.currentTimeMillis(), 100, "A", "ok", qcUser.getId(), "127.0.0.1")));
    }

    @Test
    void harvestTaskNotAssignableToQcWorker() {
        CreateTaskRequest request = new CreateTaskRequest();
        request.setWorkerId(qcUser.getId());
        request.setTaskType(EventType.HARVEST);
        UnprocessableEntityException ex = assertThrows(UnprocessableEntityException.class,
                () -> taskFacade.createTask(batch.getId(), request));
        assertEquals(ErrorCode.EVENT_SCHEMA_INVALID.getCode(), ex.getCode());
    }

    @Test
    void sampleTestingTaskAssignableToQcWorker() {
        CreateTaskRequest request = new CreateTaskRequest();
        request.setWorkerId(qcUser.getId());
        request.setTaskType(EventType.START_SAMPLE_TESTING);
        assertNotNull(taskFacade.createTask(batch.getId(), request));
    }

    @Test
    void engineerCanSavePassedConclusion() {
        actAs(principalOf(engineer), principal);
        QcResult result = qcService.recordQc(qcCommand(engineer.getId(), true));
        assertNotNull(result);
        assertEquals(QcRecordStatus.QC_PASSED, result.record().getStatus());
    }

    @Test
    void engineerCanSaveFailedConclusion() {
        actAs(principalOf(engineer), principal);
        QcResult result = qcService.recordQc(qcCommand(engineer.getId(), false));
        assertNotNull(result);
        assertNotEquals(QcRecordStatus.QC_PASSED, result.record().getStatus());
    }
}
