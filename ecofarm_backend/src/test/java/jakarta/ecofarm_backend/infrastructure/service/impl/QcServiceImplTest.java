package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.QcRecordStatus;
import jakarta.ecofarm_backend.common.enums.ReviewAction;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QcRecord;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Role;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Variety;
import jakarta.ecofarm_backend.infrastructure.service.AuditLogService;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.HarvestCommand;
import jakarta.ecofarm_backend.infrastructure.service.HarvestResult;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.QcRecordCommand;
import jakarta.ecofarm_backend.infrastructure.service.QcRecordService;
import jakarta.ecofarm_backend.infrastructure.service.QcResult;
import jakarta.ecofarm_backend.infrastructure.service.QcReviewCommand;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.modules.event.facade.BatchTaskFacade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.invokePrivate;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class QcServiceImplTest {
    private QcServiceImpl service;
    private Batch batch;
    private User reviewer;
    private QcRecord pendingRecord;
    private CultivationEvent linkedEvent;
    private int merged, savedEvents, savedBatches, auditLogs;

    @BeforeEach
    void setUp() {
        batch = Batch.builder().id(1L).batchCode("DL-TEST").status(BatchStatus.SAMPLE_TESTING).build();
        reviewer = user(9L, RoleEnum.ADMIN);
        pendingRecord = QcRecord.builder().id(5L).batch(batch).status(QcRecordStatus.PENDING_REVIEW).build();
        linkedEvent = CultivationEvent.builder()
                .id(7L)
                .batch(batch)
                .eventType(EventType.QC)
                .reviewStatus(EventReviewStatus.UNREVIEWED)
                .status(EventChainStatus.PENDING)
                .build();
        merged = savedEvents = savedBatches = auditLogs = 0;

        service = new QcServiceImpl();
        UserService userService = proxy(UserService.class, (p, m, a) ->
                "findById".equals(m.getName()) ? Optional.of(reviewer) : unexpected(m.getName()));
        BatchService batchService = proxy(BatchService.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> batch;
            case "save" -> { savedBatches++; yield batch; }
            case "isAssigned" -> true;
            default -> unexpected(m.getName());
        });
        QcRecordService qcRecordService = proxy(QcRecordService.class, (p, m, a) -> switch (m.getName()) {
            case "findLatestByBatchId" -> pendingRecord;
            case "merge" -> { merged++; yield pendingRecord; }
            case "findByBatchId" -> List.of();
            case "countByBatchId" -> 0;
            case "persist" -> a[0];
            default -> unexpected(m.getName());
        });
        CultivationEventService eventService = proxy(CultivationEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findByBatchIdOrderBySeqAsc" -> List.of(linkedEvent);
            case "findTopByBatchIdOrderBySeqDesc" -> Optional.empty();
            case "save" -> { savedEvents++; yield a[0]; }
            default -> unexpected(m.getName());
        });
        AuditLogService auditLogService = proxy(AuditLogService.class, (p, m, a) -> {
            auditLogs++;
            return null;
        });
        inject(service, "userService", userService);
        inject(service, "batchService", batchService);
        inject(service, "qcRecordService", qcRecordService);
        inject(service, "cultivationEventService", eventService);
        inject(service, "auditLogService", auditLogService);
        inject(service, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findNextSeqByBatchIdHash" -> 1;
            case "persist" -> null;
            default -> 1;
        }));
        inject(service, "besuClient", new FailingBesuClient());
        inject(service, "batchTaskFacade", proxy(BatchTaskFacade.class, (p, m, a) -> null));
    }

    private static User user(Long id, RoleEnum... roles) {
        return User.builder().id(id).email("u" + id + "@ecofarm.local")
                .roles(java.util.Arrays.stream(roles)
                        .<Role>map(r -> Role.builder().roleName(r).build()).toList())
                .build();
    }

    private static Object unexpected(String method) {
        throw new AssertionError("Unexpected service call: " + method);
    }

    private static final class FailingBesuClient extends BesuClient {
        @Override public String sendTransaction(String data) { throw new IllegalStateException("no chain in unit test"); }
        @Override public long getCurrentBlockNumber() throws IOException { return 0L; }
    }

    private QcServiceImpl.QcAssessment assess(boolean passed, double brix, double weight,
                                              CultivationEvent isolation, int attempt) {
        Batch varietyBatch = Batch.builder().id(2L).batchCode("DL-QC")
                .variety(Variety.builder().growthCycleDays(80).build())
                .startDate(Instant.now().minus(60, ChronoUnit.DAYS).toEpochMilli()).build();
        List<CultivationEvent> events = isolation == null ? List.of() : List.of(isolation);
        QcRecordCommand command = new QcRecordCommand(
                2L, List.of(), List.of(), passed, null,
                System.currentTimeMillis(), null, null, 9L, "127.0.0.1"
        );
        return invokePrivate(service, "evaluateQc", QcServiceImpl.EvaluateQcParam.builder()
                .batch(varietyBatch).events(events).command(command)
                .currentAttempt(attempt).avgBrix(brix).avgWeight(weight).build());
    }

    private static CultivationEvent isolationDaysAgo(long days) {
        return CultivationEvent.builder().eventType(EventType.POLLINATION_ISOLATION)
                .recordedAt(System.currentTimeMillis() - days * 86_400_000L).build();
    }

    @Test
    void noIsolationEventEngineerConfirmsPass() {
        QcServiceImpl.QcAssessment a = assess(true, 14.0, 1.5, null, 1);
        assertTrue(a.passed());
        assertEquals(QcRecordStatus.QC_PASSED, a.status());
        assertEquals(0, a.deficitDays());
        assertFalse(a.systemSuggestedPassed());
    }

    @Test
    void noIsolationEventWithoutEngineerConfirmationWaitsForReview() {
        QcServiceImpl.QcAssessment a = assess(false, 14.0, 1.5, null, 1);
        assertFalse(a.passed());
        assertEquals(QcRecordStatus.PENDING_REVIEW, a.status());
        assertEquals("WAITING_ADMIN_ISOLATION_APPROVAL", a.failureReason());
    }

    @Test
    void enoughIsolationDaysAndQualityPass() {
        QcServiceImpl.QcAssessment a = assess(true, 14.0, 1.5, isolationDaysAgo(20), 1);
        assertTrue(a.passed());
        assertEquals(QcRecordStatus.QC_PASSED, a.status());
        assertEquals(0, a.deficitDays());
        assertEquals(20L, a.actualIsolationDays());
        assertTrue(a.systemSuggestedPassed());
    }

    @Test
    void isolationDeficitWithoutOverrideRejectsWithDeficit() {
        QcServiceImpl.QcAssessment a = assess(false, 14.0, 1.5, isolationDaysAgo(5), 1);
        assertFalse(a.passed());
        assertEquals(QcRecordStatus.REJECTED, a.status());
        assertEquals(10, a.deficitDays());
        assertEquals("QUARANTINE_NOT_MET:DEFICIT_10", a.failureReason());
    }

    @Test
    void isolationDeficitWithEngineerOverrideStillPassesButSuggestionIsFalse() {
        QcServiceImpl.QcAssessment a = assess(true, 14.0, 1.5, isolationDaysAgo(5), 1);
        assertTrue(a.passed());
        assertEquals(QcRecordStatus.QC_PASSED, a.status());
        assertFalse(a.systemSuggestedPassed());
    }

    @Test
    void thirdFailedAttemptBecomesRejected() {
        QcServiceImpl.QcAssessment a = assess(false, 12.0, 2.0, isolationDaysAgo(20), 3);
        assertEquals(QcRecordStatus.REJECTED, a.status());
        assertEquals("QUALITY_NOT_MET", a.failureReason());
    }

    @Test
    void earlierFailedAttemptAllowsRetry() {
        QcServiceImpl.QcAssessment a = assess(false, 12.0, 2.0, isolationDaysAgo(20), 1);
        assertEquals(QcRecordStatus.FAILED, a.status());
        assertFalse(a.systemSuggestedPassed());
    }

    private QcReviewCommand reviewCommand(String decision, String note) {
        ReviewAction action = ReviewAction.fromCode(decision);
        return new QcReviewCommand(1L, action, note, 9L, "127.0.0.1");
    }

    @Test
    void approveMovesRecordToQcPassedAndBatchToSampleTesting() {
        QcResult result = service.reviewQc(reviewCommand("APPROVED", "  hop le  "));
        assertEquals(QcRecordStatus.QC_PASSED, pendingRecord.getStatus());
        assertEquals("hop le", pendingRecord.getNotes());
        assertTrue(pendingRecord.getTestResults().contains("\"passed\":true"));
        assertTrue(pendingRecord.getTestResults().contains("\"adminDecision\":\"APPROVED\""));
        assertEquals(BatchStatus.SAMPLE_TESTING, batch.getStatus());
        assertEquals(EventReviewStatus.APPROVED, linkedEvent.getReviewStatus());
        assertEquals(EventChainStatus.CONFIRMED, linkedEvent.getStatus());
        assertEquals(1, merged);
        assertEquals(1, savedEvents);
        assertEquals(1, savedBatches);
        assertEquals(1, auditLogs);
        assertEquals(QcRecordStatus.QC_PASSED, result.record().getStatus());
    }

    @Test
    void rejectSetsFailureReasonAndEventNotes() {
        service.reviewQc(reviewCommand("REJECTED", "khong dat"));
        assertEquals(QcRecordStatus.REJECTED, pendingRecord.getStatus());
        assertTrue(pendingRecord.getTestResults().contains("\"passed\":false"));
        assertTrue(pendingRecord.getTestResults().contains("REVIEW_REJECTED: khong dat"));
        assertEquals(BatchStatus.REJECTED, batch.getStatus());
        assertEquals(EventReviewStatus.REJECTED, linkedEvent.getReviewStatus());
        assertEquals(EventChainStatus.SUPERSEDED, linkedEvent.getStatus());
        assertEquals("khong dat", linkedEvent.getNotes());
    }

    @Test
    void blankNoteIsRejectedBeforeAnyMutation() {
        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.reviewQc(reviewCommand("APPROVED", "   ")));
        assertEquals(ErrorCode.QC_ADMIN_NOTE_REQUIRED.getCode(), ex.getCode());
        assertEquals(0, merged);
    }

    @Test
    void nonReviewerRoleIsDenied() {
        reviewer = user(9L, RoleEnum.FARMER);
        assertThrows(PermissionDeniedException.class,
                () -> service.reviewQc(reviewCommand("APPROVED", "hop le")));
        assertEquals(0, merged);
    }

    @Test
    void documentsCurrentNpeOnNullDecision() {
        assertThrows(NullPointerException.class, () -> service.reviewQc(reviewCommand(null, "hop le")));
    }

    @Test
    void documentsCurrentNpeOnNullRoles() {
        reviewer = User.builder().id(9L).roles(null).build();
        assertThrows(NullPointerException.class, () -> service.reviewQc(reviewCommand("APPROVED", "hop le")));
    }

    @Test
    void harvestRequiresSampleTestingAndQcPassed() {
        batch.applyStatus(BatchStatus.FRUIT_GROWING);
        ConflictException ex = assertThrows(ConflictException.class,
                () -> service.harvestBatch(new HarvestCommand(1L, null, null, null, null, 9L, "127.0.0.1")));
        assertEquals(ErrorCode.PRE_HARVEST_QC_REQUIRED.getCode(), ex.getCode());
    }

    @Test
    void harvestMovesBatchToHarvestedWhenQcPassed() {
        pendingRecord.applyStatus(QcRecordStatus.QC_PASSED);
        HarvestResult result = service.harvestBatch(new HarvestCommand(1L, System.currentTimeMillis(), 100, "Zone A", "ok", 9L, "127.0.0.1"));

        assertEquals(BatchStatus.HARVESTED, batch.getStatus());
        assertNotNull(batch.getActualHarvestDate());
        assertNotNull(result.eventHash());
        assertEquals(1, savedEvents);
        assertEquals(1, auditLogs);
    }

    @Test
    void recordQcRejectsBatchOutsideQuarantineOrSampleTesting() {
        batch.applyStatus(BatchStatus.SEEDED);
        QcRecordCommand cmd = new QcRecordCommand(
                1L,
                List.of(13.5, 14.0, 14.2, 13.8, 14.5),
                List.of(1.4, 1.5, 1.6, 1.4, 1.5),
                true, null, System.currentTimeMillis(), "ok", null, 9L, "127.0.0.1"
        );
        ConflictException ex = assertThrows(ConflictException.class, () -> service.recordQc(cmd));
        assertEquals(ErrorCode.QC_BATCH_STATUS_INVALID.getCode(), ex.getCode());
    }

    @Test
    void recordQcRejectsOutOfRangeSampleValues() {
        batch.applyStatus(BatchStatus.QUARANTINE);
        QcRecordCommand cmd = new QcRecordCommand(
                1L,
                List.of(35.0, 14.0, 14.2, 13.8, 14.5),
                List.of(1.4, 1.5, 1.6, 1.4, 1.5),
                true, null, System.currentTimeMillis(), "ok", null, 9L, "127.0.0.1"
        );
        ConflictException ex = assertThrows(ConflictException.class, () -> service.recordQc(cmd));
        assertEquals(ErrorCode.QC_SAMPLE_VALUE_INVALID.getCode(), ex.getCode());
    }

    @Test
    void recordQcAdvancesQuarantineBatchToSampleTesting() {
        batch.applyStatus(BatchStatus.QUARANTINE);
        QcRecordCommand cmd = new QcRecordCommand(
                1L,
                List.of(13.5, 14.0, 14.2, 13.8, 14.5),
                List.of(1.4, 1.5, 1.6, 1.4, 1.5),
                true, null, System.currentTimeMillis(), "ok", null, 9L, "127.0.0.1"
        );
        QcResult res = service.recordQc(cmd);
        assertEquals(BatchStatus.SAMPLE_TESTING, batch.getStatus());
        assertEquals(QcRecordStatus.QC_PASSED, res.record().getStatus());
    }

    @Test
    @SuppressWarnings("unchecked")
    void evaluateQcUsesVarietyThresholdsAndToleranceFromEntity() {
        Variety customVariety = Variety.builder()
                .growthCycleDays(75)
                .minIsolationDays(14)
                .minBrix(new java.math.BigDecimal("15.0"))
                .maxBrix(new java.math.BigDecimal("18.0"))
                .minWeight(new java.math.BigDecimal("1.5"))
                .maxWeight(new java.math.BigDecimal("2.5"))
                .toleranceMinBrix(new java.math.BigDecimal("14.0"))
                .toleranceMaxBrix(new java.math.BigDecimal("19.0"))
                .toleranceMinWeight(new java.math.BigDecimal("1.2"))
                .toleranceMaxWeight(new java.math.BigDecimal("2.8"))
                .build();
        Batch customBatch = Batch.builder()
                .id(3L)
                .batchCode("DL-CUSTOM")
                .variety(customVariety)
                .startDate(Instant.now().minus(60, ChronoUnit.DAYS).toEpochMilli())
                .build();
        QcRecordCommand cmd = new QcRecordCommand(
                3L, List.of(), List.of(), true, null,
                System.currentTimeMillis(), null, null, 9L, "127.0.0.1"
        );

        QcServiceImpl.QcAssessment passAssess = invokePrivate(service, "evaluateQc",
                QcServiceImpl.EvaluateQcParam.builder()
                        .batch(customBatch).events(List.of(isolationDaysAgo(16)))
                        .command(cmd).currentAttempt(1).avgBrix(16.5).avgWeight(2.2).build());

        assertTrue(passAssess.systemSuggestedPassed());
        var brixMap = (java.util.Map<String, Object>) passAssess.criteriaEvaluation().get("brix");
        var weightMap = (java.util.Map<String, Object>) passAssess.criteriaEvaluation().get("weight");
        assertEquals("15.0 - 18.0 °Bx", brixMap.get("standardRange"));
        assertEquals("14.0 - 19.0 °Bx", brixMap.get("toleranceRange"));
        assertEquals(true, brixMap.get("passed"));
        assertEquals(true, brixMap.get("withinTolerance"));
        assertEquals("1.5 - 2.5 kg", weightMap.get("standardRange"));
        assertEquals("1.2 - 2.8 kg", weightMap.get("toleranceRange"));
        assertEquals(true, weightMap.get("passed"));
        assertEquals(true, weightMap.get("withinTolerance"));

        QcServiceImpl.QcAssessment tolAssess = invokePrivate(service, "evaluateQc",
                QcServiceImpl.EvaluateQcParam.builder()
                        .batch(customBatch).events(List.of(isolationDaysAgo(16)))
                        .command(cmd).currentAttempt(1).avgBrix(14.5).avgWeight(1.3).build());

        assertFalse(tolAssess.systemSuggestedPassed());
        var brixTolMap = (java.util.Map<String, Object>) tolAssess.criteriaEvaluation().get("brix");
        var weightTolMap = (java.util.Map<String, Object>) tolAssess.criteriaEvaluation().get("weight");
        assertEquals(false, brixTolMap.get("passed"));
        assertEquals(true, brixTolMap.get("withinTolerance"));
        assertEquals(false, weightTolMap.get("passed"));
        assertEquals(true, weightTolMap.get("withinTolerance"));
    }

    @Test
    void recordQcCountsPassingSamplesUsingVarietyThresholds() {
        Variety customVariety = Variety.builder()
                .minBrix(new java.math.BigDecimal("16.0"))
                .maxBrix(new java.math.BigDecimal("18.0"))
                .minWeight(new java.math.BigDecimal("2.0"))
                .maxWeight(new java.math.BigDecimal("3.0"))
                .build();
        batch.setVariety(customVariety);
        batch.applyStatus(BatchStatus.QUARANTINE);
        QcRecordCommand cmd = new QcRecordCommand(
                1L,
                List.of(16.5, 17.0, 17.5, 14.0, 16.0),
                List.of(2.2, 2.5, 2.8, 1.5, 2.1),
                true, null, System.currentTimeMillis(), "ok", null, 9L, "127.0.0.1"
        );
        QcResult res = service.recordQc(cmd);
        assertEquals(4, res.record().getPassCount());
        assertEquals(1, res.record().getFailCount());
    }

    @Test
    void harvestKeepsBesuTxHashEvenWhenBlockNumberLookupFails() {
        pendingRecord.applyStatus(QcRecordStatus.QC_PASSED);
        java.util.List<jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent> outboxes = new java.util.ArrayList<>();
        inject(service, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findNextSeqByBatchIdHash" -> 1;
            case "persist" -> {
                outboxes.add((jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent) a[0]);
                yield null;
            }
            default -> 1;
        }));
        inject(service, "besuClient", new BesuClient() {
            @Override public String sendTransaction(String data) { return "0xHARVEST_TX"; }
            @Override public long getCurrentBlockNumber() throws IOException { throw new IOException("block lookup hiccup"); }
        });

        HarvestResult result = service.harvestBatch(new HarvestCommand(1L, System.currentTimeMillis(), 100, "Zone A", "ok", 9L, "127.0.0.1"));

        assertEquals("0xHARVEST_TX", result.besuTxHash());
        assertNull(result.besuBlockNumber());
        assertEquals(1, outboxes.size());
        assertEquals(jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent.OutboxStatus.SUCCESS,
                outboxes.get(0).getStatus());
    }
}
