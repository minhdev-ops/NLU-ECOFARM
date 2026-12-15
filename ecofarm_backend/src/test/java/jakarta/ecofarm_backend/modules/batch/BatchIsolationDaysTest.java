package jakarta.ecofarm_backend.modules.batch;

import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.QcRecordStatus;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.exception.UnprocessableEntityException;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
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
import jakarta.ecofarm_backend.infrastructure.service.QcRecordCommand;
import jakarta.ecofarm_backend.infrastructure.service.QcRecordService;
import jakarta.ecofarm_backend.infrastructure.service.QcResult;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.infrastructure.service.impl.EventSchemaServiceImpl;
import jakarta.ecofarm_backend.infrastructure.service.impl.QcServiceImpl;
import jakarta.ecofarm_backend.modules.event.dto.CreateEventRequest;
import jakarta.ecofarm_backend.modules.event.dto.EventResponse;
import jakarta.ecofarm_backend.modules.event.facade.BatchTaskFacade;
import jakarta.ecofarm_backend.modules.event.facade.impl.EventFacadeImpl;
import jakarta.ws.rs.core.SecurityContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.invokePrivate;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Batch Isolation Days (Ngày cách ly phụ thuộc Variety của Batch) - Valid & Invalid Unit Tests")
class BatchIsolationDaysTest {

    private static final LocalDate BASE_HARVEST_DATE = LocalDate.of(2026, 12, 14);
    private static final ZoneId ZONE = ZoneId.systemDefault();

    private static long epochAtNoon(LocalDate date) {
        return date.atTime(12, 0).atZone(ZONE).toInstant().toEpochMilli();
    }

    private static Variety buildVariety(String code, String name, Integer minIsolationDays) {
        return Variety.builder()
                .id(10L)
                .code(code)
                .name(name)
                .growthCycleDays(75)
                .minIsolationDays(minIsolationDays)
                .minBrix(new BigDecimal("14.0"))
                .maxBrix(new BigDecimal("17.0"))
                .minWeight(new BigDecimal("1.2"))
                .maxWeight(new BigDecimal("2.2"))
                .build();
    }

    private static Batch buildBatch(BatchStatus status, Variety variety) {
        return Batch.builder()
                .id(1L)
                .batchCode("DL-GH1-141226")
                .status(status)
                .variety(variety)
                .startDate(epochAtNoon(BASE_HARVEST_DATE.minusDays(70)))
                .build();
    }

    private static final class TestHarness {
        final EventFacadeImpl eventFacade = new EventFacadeImpl();
        final QcServiceImpl qcService = new QcServiceImpl();
        final User engineer = User.builder()
                .id(10L)
                .fullName("Kỹ sư An")
                .email("ks@ecofarm.local")
                .roles(List.of(Role.builder().roleName(RoleEnum.ENGINEER).build()))
                .build();
        final List<CultivationEvent> savedEvents = new ArrayList<>();
        final List<OutboxEvent> savedOutbox = new ArrayList<>();
        final AtomicLong nextEventId = new AtomicLong(100L);
        final AtomicInteger nextSeq = new AtomicInteger(0);
        Batch batch;

        void setBatch(Batch next) {
            if (next.getCreatedBy() == null) {
                next.setCreatedBy(engineer);
            }
            if (next.getAssignedEngineer() == null) {
                next.setAssignedEngineer(engineer);
            }
            this.batch = next;
        }

        TestHarness(Batch initialBatch) {
            setBatch(initialBatch);

            CurrentUserUtil currentUser = new CurrentUserUtil();
            inject(currentUser, "securityContext", new SecurityContext() {
                @Override
                public Principal getUserPrincipal() {
                    return UserSecurityDetailsPrincipal.builder()
                            .id(engineer.getId())
                            .email(engineer.getEmail())
                            .roles(Set.of("ENGINEER"))
                            .build();
                }

                @Override public boolean isUserInRole(String role) { return "ENGINEER".equals(role); }
                @Override public boolean isSecure() { return false; }
                @Override public String getAuthenticationScheme() { return "Cookie"; }
            });

            BatchService batchService = proxy(BatchService.class, (p, m, args) -> switch (m.getName()) {
                case "findById" -> batch;
                case "findAssignments" -> List.of();
                case "isAssigned" -> true;
                case "save" -> args[0];
                default -> null;
            });

            CultivationEventService eventService = proxy(CultivationEventService.class, (p, m, args) -> switch (m.getName()) {
                case "findByBatchIdOrderBySeqAsc" -> savedEvents;
                case "findTopByBatchIdOrderBySeqDesc" -> savedEvents.isEmpty()
                        ? Optional.empty()
                        : Optional.of(savedEvents.get(savedEvents.size() - 1));
                case "save" -> {
                    CultivationEvent ev = (CultivationEvent) args[0];
                    if (ev.getId() == null) {
                        inject(ev, "id", nextEventId.getAndIncrement());
                        savedEvents.add(ev);
                    }
                    yield ev;
                }
                default -> null;
            });

            OutboxEventService outboxService = proxy(OutboxEventService.class, (p, m, args) -> switch (m.getName()) {
                case "findNextSeqByBatchIdHash" -> nextSeq.incrementAndGet();
                case "persist" -> {
                    savedOutbox.add((OutboxEvent) args[0]);
                    yield null;
                }
                default -> 1;
            });

            UserService userService = proxy(UserService.class, (p, m, args) -> switch (m.getName()) {
                case "findById" -> Optional.of(engineer);
                default -> Optional.empty();
            });

            BatchTaskService batchTaskService = proxy(BatchTaskService.class, (p, m, args) -> switch (m.getName()) {
                case "findByCompletionEventId" -> Optional.empty();
                case "findByBatchAndStatus" -> List.of();
                case "save" -> args[0];
                default -> null;
            });

            QcRecordService qcRecordService = proxy(QcRecordService.class, (p, m, args) -> switch (m.getName()) {
                case "findByBatchId" -> List.of();
                case "countByBatchId" -> 0;
                case "persist" -> args[0];
                default -> null;
            });

            inject(eventFacade, "currentUser", currentUser);
            inject(eventFacade, "batchService", batchService);
            inject(eventFacade, "cultivationEventService", eventService);
            inject(eventFacade, "outboxEventService", outboxService);
            inject(eventFacade, "userService", userService);
            inject(eventFacade, "batchTaskService", batchTaskService);
            inject(eventFacade, "eventSchemaService", new EventSchemaServiceImpl());

            inject(qcService, "userService", userService);
            inject(qcService, "batchService", batchService);
            inject(qcService, "qcRecordService", qcRecordService);
            inject(qcService, "cultivationEventService", eventService);
            inject(qcService, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));
            inject(qcService, "outboxEventService", outboxService);
            inject(qcService, "besuClient", new BesuClient() {
                @Override public String sendTransaction(String data) { throw new IllegalStateException("offline"); }
                @Override public long getCurrentBlockNumber() throws IOException { return 0L; }
            });
            inject(qcService, "batchTaskFacade", proxy(BatchTaskFacade.class, (p, m, a) -> null));
        }

        CreateEventRequest isolationRequest(LocalDate stoppedDate, Integer isolationDays) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("stoppedAt", stoppedDate.atTime(8, 0).toString());
            if (isolationDays != null) {
                data.put("isolationDays", isolationDays);
            }
            data.put("reason", "Ngừng phân thuốc chuẩn bị thu hoạch");

            CreateEventRequest req = new CreateEventRequest();
            req.setEventType(EventType.POLLINATION_ISOLATION);
            req.setData(data);
            req.setNotes("Bắt đầu giai đoạn cách ly");
            return req;
        }

        QcRecordCommand qcCommand(boolean passed, LocalDate harvestDate) {
            return new QcRecordCommand(
                    batch.getId(),
                    List.of(15.0, 15.2, 15.5, 14.8, 15.0),
                    List.of(1.5, 1.6, 1.7, 1.5, 1.6),
                    passed,
                    null,
                    epochAtNoon(harvestDate),
                    "Kiểm định QC trước thu hoạch",
                    null,
                    engineer.getId(),
                    "127.0.0.1"
            );
        }

        QcServiceImpl.QcAssessment evaluateQc(boolean passed, LocalDate harvestDate) {
            return invokePrivate(qcService, "evaluateQc",
                    QcServiceImpl.EvaluateQcParam.builder()
                            .batch(batch)
                            .events(savedEvents)
                            .command(qcCommand(passed, harvestDate))
                            .currentAttempt(1)
                            .avgBrix(15.1)
                            .avgWeight(1.58)
                            .build());
        }
    }

    @Nested
    @DisplayName("1. Ngày cách ly của cùng 1 Batch đúng/sai phụ thuộc trực tiếp vào Variety của Batch")
    class VarietyDrivenIsolationTests {

        @Test
        @DisplayName("Cùng 10 ngày cách ly: Variety minIsolationDays=7 -> VALID cả lúc ghi nhận sự kiện và lúc QC")
        void tenDaysIsValidWhenBatchVarietyRequires7Days() {
            Variety shortVariety = buildVariety("DL-SHORT", "Dưa ngắn ngày", 7);
            TestHarness h = new TestHarness(buildBatch(BatchStatus.SWEETENING, shortVariety));

            // 1. Ghi nhận sự kiện cách ly với 10 ngày (>= 7) và stoppedAt cách ngày thu hoạch 10 ngày
            EventResponse ev = h.eventFacade.createEvent(
                    h.batch.getId(),
                    h.isolationRequest(BASE_HARVEST_DATE.minusDays(10), 10)
            ).getData();
            assertNotNull(ev);
            assertEquals(BatchStatus.QUARANTINE, h.batch.getStatus());

            // 2. QC đánh giá theo variety.minIsolationDays = 7 (đọc stoppedAt từ eventData dù recordedAt = now)
            QcServiceImpl.QcAssessment assessment = h.evaluateQc(true, BASE_HARVEST_DATE);
            assertTrue(assessment.passed());
            assertEquals(QcRecordStatus.QC_PASSED, assessment.status());
            assertEquals(7, assessment.requiredIsolationDays());
            assertEquals(10L, assessment.actualIsolationDays());
            assertEquals(0, assessment.deficitDays());
            assertTrue(assessment.systemSuggestedPassed());

            QcResult qcResult = h.qcService.recordQc(h.qcCommand(true, BASE_HARVEST_DATE));
            assertEquals(QcRecordStatus.QC_PASSED, qcResult.record().getStatus());
            assertEquals(BatchStatus.SAMPLE_TESTING, h.batch.getStatus());
        }

        @Test
        @DisplayName("Cùng 10 ngày cách ly: Variety minIsolationDays=14 -> INVALID cả lúc ghi nhận sự kiện lẫn lúc QC")
        void sameTenDaysIsInvalidWhenBatchVarietyRequires14Days() {
            Variety standardVariety = buildVariety("DL-STD", "Dưa chuẩn 14 ngày", 14);
            TestHarness h = new TestHarness(buildBatch(BatchStatus.SWEETENING, standardVariety));

            // 1. Ghi nhận sự kiện cách ly với 10 ngày (< 14) -> bị chặn ngay
            UnprocessableEntityException ex = assertThrows(
                    UnprocessableEntityException.class,
                    () -> h.eventFacade.createEvent(
                            h.batch.getId(),
                            h.isolationRequest(BASE_HARVEST_DATE.minusDays(10), 10)
                    )
            );
            assertEquals(ErrorCode.EVENT_ORDER_INVALID.getCode(), ex.getCode());
            assertTrue(ex.getErrors().stream().anyMatch(msg -> msg.contains("14")));
            assertTrue(h.savedEvents.isEmpty());

            // 2. Giả sử lô đã có sự kiện cách ly từ 10 ngày trước, nhưng tới lúc QC chỉ mới đủ 10/14 ngày -> REJECTED
            h.batch.applyStatus(BatchStatus.QUARANTINE);
            h.savedEvents.add(CultivationEvent.builder()
                    .eventType(EventType.POLLINATION_ISOLATION)
                    .status(EventChainStatus.CONFIRMED)
                    .reviewStatus(EventReviewStatus.APPROVED)
                    .eventData("{\"data\":{\"stoppedAt\":\"" + BASE_HARVEST_DATE.minusDays(10) + "T08:00:00Z\",\"isolationDays\":14}}")
                    .recordedAt(System.currentTimeMillis())
                    .build());

            QcServiceImpl.QcAssessment assessment = h.evaluateQc(false, BASE_HARVEST_DATE);
            assertFalse(assessment.passed());
            assertEquals(QcRecordStatus.REJECTED, assessment.status());
            assertEquals(14, assessment.requiredIsolationDays());
            assertEquals(10L, assessment.actualIsolationDays());
            assertEquals(4, assessment.deficitDays());
            assertEquals("QUARANTINE_NOT_MET:DEFICIT_4", assessment.failureReason());
            assertFalse(assessment.systemSuggestedPassed());

            QcResult qcResult = h.qcService.recordQc(h.qcCommand(false, BASE_HARVEST_DATE));
            assertEquals(QcRecordStatus.REJECTED, qcResult.record().getStatus());
            assertEquals(BatchStatus.REJECTED, h.batch.getStatus());
        }

        @Test
        @DisplayName("15 ngày cách ly vẫn INVALID nếu Variety của Batch yêu cầu 20 ngày (không hardcode 15 ngày)")
        void fifteenDaysIsInvalidWhenBatchVarietyRequires20Days() {
            Variety strictVariety = buildVariety("DL-STRICT", "Dưa cách ly dài 20 ngày", 20);
            TestHarness h = new TestHarness(buildBatch(BatchStatus.SWEETENING, strictVariety));

            // Ghi nhận 15 ngày < 20 -> INVALID
            UnprocessableEntityException ex = assertThrows(
                    UnprocessableEntityException.class,
                    () -> h.eventFacade.createEvent(
                            h.batch.getId(),
                            h.isolationRequest(BASE_HARVEST_DATE.minusDays(15), 15)
                    )
            );
            assertEquals(ErrorCode.EVENT_ORDER_INVALID.getCode(), ex.getCode());
            assertTrue(ex.getErrors().stream().anyMatch(msg -> msg.contains("20")));

            // Đánh giá QC sau đúng 15 ngày (< 20 của variety) -> INVALID, thiếu 5 ngày
            h.batch.applyStatus(BatchStatus.QUARANTINE);
            h.savedEvents.add(CultivationEvent.builder()
                    .eventType(EventType.POLLINATION_ISOLATION)
                    .status(EventChainStatus.CONFIRMED)
                    .reviewStatus(EventReviewStatus.APPROVED)
                    .eventData("{\"data\":{\"stoppedAt\":\"" + BASE_HARVEST_DATE.minusDays(15) + "T08:00\"}}")
                    .recordedAt(System.currentTimeMillis())
                    .build());

            QcServiceImpl.QcAssessment assessment = h.evaluateQc(false, BASE_HARVEST_DATE);
            assertFalse(assessment.passed());
            assertEquals(QcRecordStatus.REJECTED, assessment.status());
            assertEquals(20, assessment.requiredIsolationDays());
            assertEquals(15L, assessment.actualIsolationDays());
            assertEquals(5, assessment.deficitDays());
            assertEquals("QUARANTINE_NOT_MET:DEFICIT_5", assessment.failureReason());
        }

        @Test
        @DisplayName("Khi đổi Variety của Batch sang giống có minIsolationDays nhỏ hơn, kết quả QC đổi từ INVALID sang VALID")
        void changingBatchVarietyChangesIsolationEvaluationResult() {
            Variety strictVariety = buildVariety("DL-18", "Giống 18 ngày", 18);
            Variety relaxedVariety = buildVariety("DL-12", "Giống 12 ngày", 12);
            TestHarness h = new TestHarness(buildBatch(BatchStatus.QUARANTINE, strictVariety));

            h.savedEvents.add(CultivationEvent.builder()
                    .eventType(EventType.POLLINATION_ISOLATION)
                    .status(EventChainStatus.CONFIRMED)
                    .reviewStatus(EventReviewStatus.APPROVED)
                    .eventData("{\"data\":{\"stoppedAt\":\"" + BASE_HARVEST_DATE.minusDays(12) + "\"}}")
                    .recordedAt(System.currentTimeMillis())
                    .build());

            // Với giống 18 ngày -> 12 ngày là INVALID (thiếu 6 ngày)
            QcServiceImpl.QcAssessment invalidAssess = h.evaluateQc(false, BASE_HARVEST_DATE);
            assertEquals(QcRecordStatus.REJECTED, invalidAssess.status());
            assertEquals(18, invalidAssess.requiredIsolationDays());
            assertEquals(6, invalidAssess.deficitDays());

            // Với giống 12 ngày -> cũng 12 ngày đó là VALID (thiếu 0 ngày)
            h.batch.setVariety(relaxedVariety);
            QcServiceImpl.QcAssessment validAssess = h.evaluateQc(true, BASE_HARVEST_DATE);
            assertEquals(QcRecordStatus.QC_PASSED, validAssess.status());
            assertEquals(12, validAssess.requiredIsolationDays());
            assertEquals(12L, validAssess.actualIsolationDays());
            assertEquals(0, validAssess.deficitDays());
            assertTrue(validAssess.systemSuggestedPassed());
        }
    }

    @Nested
    @DisplayName("2. Ghi nhận sự kiện cách ly (POLLINATION_ISOLATION) - Boundary & Validation")
    class RecordIsolationEventTests {

        private TestHarness h;

        @BeforeEach
        void setUp() {
            h = new TestHarness(buildBatch(BatchStatus.SWEETENING, buildVariety("DL-ICHIBA", "Ichiba", 14)));
        }

        @Test
        @DisplayName("Valid: số ngày cách ly đúng biên (14 == 14) -> chuyển sang QUARANTINE")
        void validAtExactVarietyMinimum() {
            EventResponse res = h.eventFacade.createEvent(
                    h.batch.getId(),
                    h.isolationRequest(BASE_HARVEST_DATE.minusDays(14), 14)
            ).getData();

            assertNotNull(res);
            assertEquals(EventType.POLLINATION_ISOLATION.name(), res.getEventType());
            assertEquals(EventReviewStatus.APPROVED.name(), res.getReviewStatus());
            assertEquals(EventChainStatus.CONFIRMED.name(), res.getStatus());
            assertEquals(BatchStatus.QUARANTINE, h.batch.getStatus());
            assertEquals(1, h.savedEvents.size());
            assertEquals(1, h.savedOutbox.size());
        }

        @Test
        @DisplayName("Valid: giống không cấu hình minIsolationDays -> fallback mặc định 15 ngày")
        void validWhenVarietyMinIsolationNullUsesDefault15() {
            h.setBatch(buildBatch(BatchStatus.SWEETENING, buildVariety("DL-DEFAULT", "Mặc định", null)));

            EventResponse res = h.eventFacade.createEvent(
                    h.batch.getId(),
                    h.isolationRequest(BASE_HARVEST_DATE.minusDays(15), 15)
            ).getData();

            assertNotNull(res);
            assertEquals(BatchStatus.QUARANTINE, h.batch.getStatus());
        }

        @Test
        @DisplayName("Invalid: thiếu 1 ngày so với variety (13 < 14), 0 hoặc âm (-1) -> EVENT_ORDER_INVALID")
        void invalidWhenBelowMinimumOrNonPositive() {
            for (int invalidDays : new int[]{13, 0, -1}) {
                UnprocessableEntityException ex = assertThrows(
                        UnprocessableEntityException.class,
                        () -> h.eventFacade.createEvent(
                                h.batch.getId(),
                                h.isolationRequest(BASE_HARVEST_DATE.minusDays(14), invalidDays)
                        )
                );
                int expected = invalidDays < 0
                        ? ErrorCode.EVENT_SCHEMA_INVALID.getCode()
                        : ErrorCode.EVENT_ORDER_INVALID.getCode();
                assertEquals(expected, ex.getCode());
            }
            assertEquals(BatchStatus.SWEETENING, h.batch.getStatus());
            assertTrue(h.savedEvents.isEmpty());
        }

        @Test
        @DisplayName("Invalid: giống không cấu hình minIsolationDays và nhập 14 < mặc định 15 -> EVENT_ORDER_INVALID")
        void invalidWhenVarietyMinIsolationNullAndBelowDefault15() {
            h.setBatch(buildBatch(BatchStatus.SWEETENING, buildVariety("DL-DEFAULT", "Mặc định", null)));

            UnprocessableEntityException ex = assertThrows(
                    UnprocessableEntityException.class,
                    () -> h.eventFacade.createEvent(
                            h.batch.getId(),
                            h.isolationRequest(BASE_HARVEST_DATE.minusDays(14), 14)
                    )
            );
            assertEquals(ErrorCode.EVENT_ORDER_INVALID.getCode(), ex.getCode());
            assertTrue(ex.getErrors().stream().anyMatch(msg -> msg.contains("15")));
        }

        @Test
        @DisplayName("Invalid: thiếu trường bắt buộc isolationDays -> EVENT_SCHEMA_INVALID")
        void invalidWhenIsolationDaysMissing() {
            UnprocessableEntityException ex = assertThrows(
                    UnprocessableEntityException.class,
                    () -> h.eventFacade.createEvent(
                            h.batch.getId(),
                            h.isolationRequest(BASE_HARVEST_DATE.minusDays(14), null)
                    )
            );
            assertEquals(ErrorCode.EVENT_SCHEMA_INVALID.getCode(), ex.getCode());
            assertTrue(ex.getErrors().stream().anyMatch(msg -> msg.contains("isolationDays")));
        }

        @Test
        @DisplayName("Invalid: batch ở sai giai đoạn (FRUIT_GROWING) -> EVENT_ORDER_INVALID")
        void invalidWhenBatchInWrongStage() {
            h.setBatch(buildBatch(BatchStatus.FRUIT_GROWING, buildVariety("DL-ICHIBA", "Ichiba", 14)));

            UnprocessableEntityException ex = assertThrows(
                    UnprocessableEntityException.class,
                    () -> h.eventFacade.createEvent(
                            h.batch.getId(),
                            h.isolationRequest(BASE_HARVEST_DATE.minusDays(14), 14)
                    )
            );
            assertEquals(ErrorCode.EVENT_ORDER_INVALID.getCode(), ex.getCode());
            assertTrue(h.savedEvents.isEmpty());
        }
    }

    @Nested
    @DisplayName("3. Kiểm định QC ngày cách ly - Edge cases & Fix kiểm tra")
    class QcIsolationEdgeCasesTests {

        private TestHarness h;

        @BeforeEach
        void setUp() {
            h = new TestHarness(buildBatch(BatchStatus.QUARANTINE, buildVariety("DL-ICHIBA", "Ichiba", 14)));
        }

        @Test
        @DisplayName("Valid: sự kiện tạo qua EventFacadeImpl (recordedAt=now, stoppedAt=14 ngày trước) được QC tính đúng 14 ngày")
        void qcReadsStoppedAtFromEventDataInsteadOfNowRecordedAt() {
            h.batch.applyStatus(BatchStatus.SWEETENING);
            h.eventFacade.createEvent(
                    h.batch.getId(),
                    h.isolationRequest(BASE_HARVEST_DATE.minusDays(14), 14)
            );

            QcServiceImpl.QcAssessment assessment = h.evaluateQc(true, BASE_HARVEST_DATE);

            assertTrue(assessment.passed());
            assertEquals(14L, assessment.actualIsolationDays());
            assertEquals(14, assessment.requiredIsolationDays());
            assertEquals(0, assessment.deficitDays());
            assertTrue(assessment.systemSuggestedPassed());
        }

        @Test
        @DisplayName("Invalid: bỏ qua sự kiện POLLINATION_ISOLATION bị SUPERSEDED hoặc REJECTED")
        void qcIgnoresSupersededAndRejectedIsolationEvents() {
            h.savedEvents.add(CultivationEvent.builder()
                    .eventType(EventType.POLLINATION_ISOLATION)
                    .status(EventChainStatus.SUPERSEDED)
                    .reviewStatus(EventReviewStatus.APPROVED)
                    .recordedAt(epochAtNoon(BASE_HARVEST_DATE.minusDays(25)))
                    .build());
            h.savedEvents.add(CultivationEvent.builder()
                    .eventType(EventType.POLLINATION_ISOLATION)
                    .status(EventChainStatus.CONFIRMED)
                    .reviewStatus(EventReviewStatus.REJECTED)
                    .recordedAt(epochAtNoon(BASE_HARVEST_DATE.minusDays(20)))
                    .build());

            QcServiceImpl.QcAssessment assessment = h.evaluateQc(false, BASE_HARVEST_DATE);

            assertFalse(assessment.passed());
            assertEquals(QcRecordStatus.PENDING_REVIEW, assessment.status());
            assertEquals("WAITING_ADMIN_ISOLATION_APPROVAL", assessment.failureReason());
            assertNull(assessment.actualIsolationDays());
        }

        @Test
        @DisplayName("Invalid: thiếu đúng 1 ngày (13/14) -> REJECTED với QUARANTINE_NOT_MET:DEFICIT_1")
        void invalidWhenShortByOneDay() {
            h.savedEvents.add(CultivationEvent.builder()
                    .eventType(EventType.POLLINATION_ISOLATION)
                    .status(EventChainStatus.CONFIRMED)
                    .reviewStatus(EventReviewStatus.APPROVED)
                    .recordedAt(epochAtNoon(BASE_HARVEST_DATE.minusDays(13)))
                    .build());

            QcServiceImpl.QcAssessment assessment = h.evaluateQc(false, BASE_HARVEST_DATE);

            assertFalse(assessment.passed());
            assertEquals(QcRecordStatus.REJECTED, assessment.status());
            assertEquals(13L, assessment.actualIsolationDays());
            assertEquals(1, assessment.deficitDays());
            assertEquals("QUARANTINE_NOT_MET:DEFICIT_1", assessment.failureReason());
        }

        @Test
        @DisplayName("Invalid: ngày thu hoạch trước ngày cách ly -> actual=0, deficit=14, REJECTED")
        void invalidWhenHarvestDateBeforeIsolationDate() {
            h.savedEvents.add(CultivationEvent.builder()
                    .eventType(EventType.POLLINATION_ISOLATION)
                    .status(EventChainStatus.CONFIRMED)
                    .reviewStatus(EventReviewStatus.APPROVED)
                    .recordedAt(epochAtNoon(BASE_HARVEST_DATE.plusDays(2)))
                    .build());

            QcServiceImpl.QcAssessment assessment = h.evaluateQc(false, BASE_HARVEST_DATE);

            assertFalse(assessment.passed());
            assertEquals(QcRecordStatus.REJECTED, assessment.status());
            assertEquals(0L, assessment.actualIsolationDays());
            assertEquals(14, assessment.deficitDays());
            assertEquals("QUARANTINE_NOT_MET:DEFICIT_14", assessment.failureReason());
        }

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("Invalid cách ly (10/14) nhưng kỹ sư override passed=true -> vẫn giữ nguyên deficitDays=4 và systemSuggestedPassed=false")
        void invalidIsolationWithEngineerOverridePreservesActualDeficit() {
            h.savedEvents.add(CultivationEvent.builder()
                    .eventType(EventType.POLLINATION_ISOLATION)
                    .status(EventChainStatus.CONFIRMED)
                    .reviewStatus(EventReviewStatus.APPROVED)
                    .recordedAt(epochAtNoon(BASE_HARVEST_DATE.minusDays(10)))
                    .build());

            QcServiceImpl.QcAssessment assessment = h.evaluateQc(true, BASE_HARVEST_DATE);

            assertTrue(assessment.passed());
            assertEquals(QcRecordStatus.QC_PASSED, assessment.status());
            assertEquals(10L, assessment.actualIsolationDays());
            assertEquals(14, assessment.requiredIsolationDays());
            assertEquals(4, assessment.deficitDays());
            assertFalse(assessment.systemSuggestedPassed());

            Map<String, Object> quarantine = (Map<String, Object>) assessment.criteriaEvaluation().get("quarantine");
            assertEquals(false, quarantine.get("passed"));
            assertEquals(4, quarantine.get("deficitDays"));
            assertEquals(14, quarantine.get("requiredDays"));
        }
    }
}
