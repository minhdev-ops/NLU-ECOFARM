package jakarta.ecofarm_backend.infrastructure.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.constant.ValidationConstants;
import jakarta.ecofarm_backend.common.enums.*;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.common.util.CanonicalJsonUtil;
import jakarta.ecofarm_backend.common.util.MerkleHashUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.*;
import jakarta.ecofarm_backend.infrastructure.service.*;
import jakarta.ecofarm_backend.modules.event.facade.BatchTaskFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.web3j.crypto.Hash;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;

@ApplicationScoped
public class QcServiceImpl implements QcService {

    private static final int DEFAULT_MIN_ISOLATION_DAYS = 15;
    private static final int DEFAULT_GROWTH_CYCLE_DAYS = 80;
    private static final double DEFAULT_MIN_BRIX = 13.0;
    private static final double DEFAULT_MAX_BRIX = 15.0;
    private static final double DEFAULT_MIN_WEIGHT = 1.2;
    private static final double DEFAULT_MAX_WEIGHT = 1.8;
    private static final double SAMPLE_MIN_BRIX = Double.parseDouble(ValidationConstants.QC_MIN_BRIX);
    private static final double SAMPLE_MAX_BRIX = Double.parseDouble(ValidationConstants.QC_MAX_BRIX);
    private static final double SAMPLE_MIN_WEIGHT = Double.parseDouble(ValidationConstants.QC_MIN_WEIGHT);
    private static final double SAMPLE_MAX_WEIGHT = Double.parseDouble(ValidationConstants.QC_MAX_WEIGHT);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Inject
    private BatchService batchService;

    @Inject
    private QcRecordService qcRecordService;

    @Inject
    private CultivationEventService cultivationEventService;

    @Inject
    private OutboxEventService outboxEventService;

    @Inject
    private AuditLogService auditLogService;

    @Inject
    private UserService userService;

    @Inject
    private BesuClient besuClient;

    @Inject
    private LedgerRecordService ledgerRecordService;

    @Inject
    private BlockchainConfig blockchainConfig;

    @Inject
    private BatchTaskFacade batchTaskFacade;

    public QcServiceImpl() {
    }

    @lombok.Builder
    public static record EvaluateQcParam(
            Batch batch,
            List<CultivationEvent> events,
            QcRecordCommand command,
            int currentAttempt,
            double avgBrix,
            double avgWeight
    ) {}

    public static record QcAssessment(
            boolean passed,
            QcRecordStatus status,
            String failureReason,
            Integer deficitDays,
            Long actualIsolationDays,
            Integer requiredIsolationDays,
            String message,
            Boolean systemSuggestedPassed,
            Long expectedHarvestDate,
            Long daysSinceSowing,
            Map<String, Object> criteriaEvaluation
    ) {}

    @Override
    public QcResult recordQc(QcRecordCommand command) {
        Batch batch = Optional.ofNullable(batchService.findById(command.batchId()))
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND));

        User actor = userService.findById(command.actorId())
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));

        validateEngineerPermission(batch, actor);
        boolean isQc = actor.getRoles().stream().anyMatch(r -> r.getRoleName() == RoleEnum.QUALITY_CONTROL);
        if (isQc && command.passed() != null) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED.getCode(),
                    "QUALITY_CONTROL không được phép quyết định đạt/không đạt QC, chỉ ghi nhận số liệu đo đạc.");
        }
        BatchStatus currentStatus = Optional.ofNullable(batch.getStatus())
                .orElse(BatchStatus.DRAFT);

        if (currentStatus != BatchStatus.QUARANTINE && currentStatus != BatchStatus.SAMPLE_TESTING) {
            throw new ConflictException(ErrorCode.QC_BATCH_STATUS_INVALID,
                    List.of("Lô đang ở trạng thái " + currentStatus + ", chỉ kiểm định QC được khi lô ở QUARANTINE hoặc SAMPLE_TESTING"));
        }

        if (command.brixSamples() == null || command.brixSamples().size() != 5 ||
                command.weightSamples() == null || command.weightSamples().size() != 5) {
            throw new ConflictException(ErrorCode.QC_SAMPLE_COUNT_INVALID);
        }

        for (Double b : command.brixSamples()) {
            if (b == null || Double.isNaN(b) || b < SAMPLE_MIN_BRIX || b > SAMPLE_MAX_BRIX) {
                throw new ConflictException(ErrorCode.QC_SAMPLE_VALUE_INVALID,
                        List.of("Giá trị độ Brix phải nằm trong khoảng "
                                + ValidationConstants.QC_MIN_BRIX + " - " + ValidationConstants.QC_MAX_BRIX));
            }
        }
        for (Double w : command.weightSamples()) {
            if (w == null || Double.isNaN(w) || w < SAMPLE_MIN_WEIGHT || w > SAMPLE_MAX_WEIGHT) {
                throw new ConflictException(ErrorCode.QC_SAMPLE_VALUE_INVALID,
                        List.of("Khối lượng mẫu phải nằm trong khoảng "
                                + ValidationConstants.QC_MIN_WEIGHT + " - " + ValidationConstants.QC_MAX_WEIGHT + " kg"));
            }
        }

        double sumBrix = command.brixSamples().stream().mapToDouble(Double::doubleValue).sum();
        double avgBrix = Math.round((sumBrix / 5.0) * 10.0) / 10.0;

        double sumWeight = command.weightSamples().stream().mapToDouble(Double::doubleValue).sum();
        double avgWeight = Math.round((sumWeight / 5.0) * 100.0) / 100.0;

        int previousAttempts = qcRecordService.countByBatchId(command.batchId());
        int currentAttempt = previousAttempts + 1;
        if (currentAttempt > 3) {
            throw new ConflictException(ErrorCode.QC_MAX_ATTEMPTS_EXCEEDED);
        }

        List<CultivationEvent> events = cultivationEventService.findByBatchIdOrderBySeqAsc(command.batchId());
        EvaluateQcParam evalParam = EvaluateQcParam.builder()
                .batch(batch)
                .events(events)
                .command(command)
                .currentAttempt(currentAttempt)
                .avgBrix(avgBrix)
                .avgWeight(avgWeight)
                .build();
        QcAssessment assessment = evaluateQc(evalParam);

        if (QcRecordStatus.REJECTED == assessment.status()) {
            batch.applyStatus(BatchStatus.REJECTED);
        } else if (currentStatus == BatchStatus.QUARANTINE) {
            batch.fire(BatchEvent.START_SAMPLE_TESTING);
        }

        supersedePreviousQcRecordsAndEvents(events, command.batchId());

        long now = System.currentTimeMillis();
        QcThresholds thresholds = resolveThresholds(batch.getVariety());
        int sampleSize = command.brixSamples().size();
        int passCount = countPassingSamples(command.brixSamples(), command.weightSamples(), thresholds);
        int failCount = sampleSize - passCount;

        Map<String, Object> testResultsMap = new LinkedHashMap<>();
        testResultsMap.put("avgBrix", avgBrix);
        testResultsMap.put("avgWeightKg", avgWeight);
        testResultsMap.put("passed", assessment.passed());
        testResultsMap.put("attemptNumber", currentAttempt);
        testResultsMap.put("failureReason", assessment.failureReason());
        testResultsMap.put("quarantineDaysRequired", assessment.requiredIsolationDays());
        testResultsMap.put("quarantineDaysActual", assessment.actualIsolationDays());
        testResultsMap.put("quarantineDaysDeficit", assessment.deficitDays());
        testResultsMap.put("brixSamples", command.brixSamples());
        testResultsMap.put("weightSamples", command.weightSamples());
        testResultsMap.put("photoHashes", Optional.ofNullable(command.photoHashes()).orElse(List.of()));
        testResultsMap.put("systemSuggestedPassed", assessment.systemSuggestedPassed());
        testResultsMap.put("expectedHarvestDate", assessment.expectedHarvestDate());
        testResultsMap.put("daysSinceSowing", assessment.daysSinceSowing());
        testResultsMap.put("criteriaEvaluation", assessment.criteriaEvaluation());

        QcRecord newQcRecord = QcRecord.builder()
                .batch(batch)
                .inspectedByUser(actor)
                .inspectedAt(now)
                .status(assessment.status())
                .sampleSize(sampleSize)
                .passCount(passCount)
                .failCount(failCount)
                .testResults(toJson(testResultsMap))
                .notes(command.notes())
                .build();
        qcRecordService.persist(newQcRecord);

        String actorRef = "usr_" + command.actorId();
        String batchKey = Optional.ofNullable(batch.getBatchCode()).orElse(String.valueOf(command.batchId()));
        String batchIdHash = Hash.sha3String(batchKey);
        int nextSeq = outboxEventService.findNextSeqByBatchIdHash(batchIdHash);
        String prevHash = resolvePrevHash(batch.getId());

        Map<String, Object> payloadMap = buildQcPayload(evalParam, assessment, actorRef, now);
        payloadMap.put("prevHash", prevHash);
        String eventPayloadJson = CanonicalJsonUtil.toCanonicalJson(payloadMap);
        String eventHash = CanonicalJsonUtil.hashJson(eventPayloadJson);

        EventChainStatus chainStatus = QcRecordStatus.PENDING_REVIEW == assessment.status()
                ? EventChainStatus.PENDING : EventChainStatus.CONFIRMED;
        EventReviewStatus reviewStatus = QcRecordStatus.PENDING_REVIEW == assessment.status()
                ? EventReviewStatus.UNREVIEWED : EventReviewStatus.APPROVED;

        CultivationEvent cultivationEvent = CultivationEvent.builder()
                .batch(batch)
                .seq(nextSeq)
                .eventType(EventType.QC)
                .status(chainStatus)
                .reviewStatus(reviewStatus)
                .recordedBy(actor)
                .recordedAt(Optional.ofNullable(command.occurredAt()).orElse(now))
                .eventData(eventPayloadJson)
                .notes(command.notes())
                .prevHash(prevHash)
                .build();
        cultivationEventService.save(cultivationEvent);

        String outboxPayloadJson = buildBesuOutboxPayload(batchIdHash, cultivationEvent.getId(), eventHash, prevHash, payloadMap);
        OutboxEvent outbox = OutboxEvent.builder()
                .batchIdHash(batchIdHash)
                .seq(nextSeq)
                .targetChain(OutboxTarget.PRIVATE)
                .payload(outboxPayloadJson)
                .status(OutboxEvent.OutboxStatus.PENDING)
                .retryCount(0)
                .build();
        outboxEventService.persist(outbox);

        batchService.save(batch);

        AuditLog auditLog = AuditLog.builder()
                .actor(actor)
                .action("QC_RECORD")
                .entityType("batches")
                .entityId(batch.getId())
                .changes(toJson(Map.of(
                        "qcRecordId", Optional.ofNullable(newQcRecord.getId()).orElse(0L),
                        "status", assessment.status(),
                        "passed", assessment.passed(),
                        "failureReason", Optional.ofNullable(assessment.failureReason()).orElse("NONE"),
                        "attemptNumber", currentAttempt,
                        "avgBrix", avgBrix,
                        "avgWeightKg", avgWeight
                )))
                .ipAddress(command.clientIp())
                .timestamp(now)
                .build();
        auditLogService.persist(auditLog);

        batchTaskFacade.autoCompleteTasksForBatch(command.batchId(), EventType.START_SAMPLE_TESTING);

        return new QcResult(newQcRecord, assessment.message(), cultivationEvent.getId());
    }

    @Override
    public QcResult reviewQc(QcReviewCommand command) {
        User reviewer = userService.findById(command.adminId())
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));

        boolean canReview = reviewer.getRoles().stream()
                .anyMatch(r -> r.getRoleName() == RoleEnum.ADMIN
                        || r.getRoleName() == RoleEnum.ENGINEER);
        if (!canReview) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        String adminNote = Optional.ofNullable(command.note())
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .orElseThrow(() -> new ConflictException(ErrorCode.QC_ADMIN_NOTE_REQUIRED));

        Batch batch = Optional.ofNullable(batchService.findById(command.batchId()))
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND));

        boolean isAdmin = reviewer.getRoles().stream()
                .anyMatch(r -> r.getRoleName() == RoleEnum.ADMIN);
        if (!isAdmin && !batch.isOwnedByEngineer(reviewer.getId())) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }

        QcRecord pendingQc = Optional.ofNullable(qcRecordService.findLatestByBatchId(command.batchId()))
                .filter(q -> q.getStatus() == QcRecordStatus.PENDING_REVIEW)
                .orElseThrow(() -> new ConflictException(ErrorCode.QC_RECORD_NOT_FOUND,
                        List.of("Không có lần kiểm định QC nào của lô đang ở trạng thái chờ kiểm duyệt")));

        long now = System.currentTimeMillis();
        boolean approved = command.action() == ReviewAction.APPROVE;

        Map<String, Object> testResultsMap = Optional.ofNullable(
                        fromJson(pendingQc.getTestResults(), new TypeReference<Map<String, Object>>() {}))
                .orElseGet(LinkedHashMap::new);

        if (approved) {
            pendingQc.applyStatus(QcRecordStatus.QC_PASSED);
            testResultsMap.put("passed", true);
            testResultsMap.put("failureReason", null);
            batch.applyStatus(BatchStatus.SAMPLE_TESTING);
        } else {
            pendingQc.applyStatus(QcRecordStatus.REJECTED);
            testResultsMap.put("passed", false);
            testResultsMap.put("failureReason", "REVIEW_REJECTED: " + adminNote);
            batch.applyStatus(BatchStatus.REJECTED);
        }
        testResultsMap.put("adminDecision", command.action().code());
        testResultsMap.put("adminNote", adminNote);

        pendingQc.setTestResults(toJson(testResultsMap));
        pendingQc.setNotes(adminNote);
        pendingQc.setReviewedByUser(reviewer);
        pendingQc.setReviewedAt(now);

        qcRecordService.merge(pendingQc);
        batchService.save(batch);

        cultivationEventService.findByBatchIdOrderBySeqAsc(batch.getId()).stream()
                .filter(e -> e.getEventType() == EventType.QC && e.getReviewStatus() == EventReviewStatus.UNREVIEWED)
                .reduce((first, second) -> second)
                .ifPresent(event -> {
                    event.setReviewStatus(approved ? EventReviewStatus.APPROVED : EventReviewStatus.REJECTED);
                    event.setStatus(approved ? EventChainStatus.CONFIRMED : EventChainStatus.SUPERSEDED);
                    event.setReviewedBy(reviewer);
                    event.setReviewedAt(now);
                    if (!approved) {
                        event.setNotes(adminNote);
                    }
                    cultivationEventService.save(event);
                });

        AuditLog auditLog = AuditLog.builder()
                .actor(reviewer)
                .action("QC_REVIEW")
                .entityType("batches")
                .entityId(batch.getId())
                .changes(toJson(Map.of(
                        "qcRecordId", Optional.ofNullable(pendingQc.getId()).orElse(0L),
                        "decision", command.action().code(),
                        "notes", adminNote,
                        "finalStatus", pendingQc.getStatus()
                )))
                .ipAddress(command.clientIp())
                .timestamp(now)
                .build();
        auditLogService.persist(auditLog);

        String msg = approved
                ? "Đã duyệt kết quả kiểm định QC; lô sẵn sàng thu hoạch"
                : "Đã từ chối kiểm định QC; lô đã bị hủy";
        return new QcResult(pendingQc, msg);
    }

    @Override
    public QcRecord getLatestQc(Long batchId) {
        Optional.ofNullable(batchService.findById(batchId))
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND));

        return qcRecordService.findLatestByBatchId(batchId);
    }

    @Override
    public HarvestResult harvestBatch(HarvestCommand command) {
        Batch batch = Optional.ofNullable(batchService.findById(command.batchId()))
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND));

        User actor = userService.findById(command.actorId())
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));

        validateHarvestPermission(batch, actor);

        QcRecord latestQc = qcRecordService.findLatestByBatchId(command.batchId());
        if (batch.getStatus() != BatchStatus.SAMPLE_TESTING
                || latestQc == null
                || latestQc.getStatus() != QcRecordStatus.QC_PASSED) {
            throw new ConflictException(ErrorCode.PRE_HARVEST_QC_REQUIRED,
                    List.of("Lô " + batch.getBatchCode() + " chưa đạt kiểm định chất lượng trước thu hoạch (trạng thái: "
                            + batch.getStatus() + "). Chỉ cho phép thu hoạch khi lô ở trạng thái SAMPLE_TESTING và đã đạt QC."));
        }

        long now = System.currentTimeMillis();
        long occurredAt = Optional.ofNullable(command.harvestedAt()).orElse(now);
        LocalDate harvestDate = LocalDate.ofInstant(Instant.ofEpochMilli(occurredAt), ZoneId.systemDefault());

        batch.setActualHarvestDate(occurredAt);
        batch.fire(BatchEvent.HARVEST);
        batchService.save(batch);

        String actorRef = "usr_" + command.actorId();
        String batchKey = Optional.ofNullable(batch.getBatchCode()).orElse(String.valueOf(command.batchId()));
        String batchIdHash = Hash.sha3String(batchKey);
        int nextSeq = outboxEventService.findNextSeqByBatchIdHash(batchIdHash);
        String prevHash = resolvePrevHash(batch.getId());

        Map<String, Object> harvestDataMap = new LinkedHashMap<>();
        harvestDataMap.put("estimatedQuantity", Optional.ofNullable(command.estimatedQuantity()).orElse(0));
        harvestDataMap.put("area", Optional.ofNullable(command.area()).orElse(""));
        harvestDataMap.put("harvestDate", harvestDate.toString());
        harvestDataMap.put("notes", Optional.ofNullable(command.notes()).orElse(""));

        Map<String, Object> payloadMap = new LinkedHashMap<>();
        payloadMap.put("schemaVersion", "1.0");
        payloadMap.put("eventType", "HARVEST");
        payloadMap.put("batchCode", Optional.ofNullable(batch.getBatchCode()).orElse(""));
        payloadMap.put("occurredAt", occurredAt);
        payloadMap.put("actorRef", actorRef);
        payloadMap.put("prevHash", prevHash);
        payloadMap.put("data", harvestDataMap);

        String payloadJson = CanonicalJsonUtil.toCanonicalJson(payloadMap);
        String eventHash = CanonicalJsonUtil.hashJson(payloadJson);

        CultivationEvent harvestEvent = CultivationEvent.builder()
                .batch(batch)
                .seq(nextSeq)
                .eventType(EventType.HARVEST)
                .status(EventChainStatus.CONFIRMED)
                .reviewStatus(EventReviewStatus.APPROVED)
                .recordedBy(actor)
                .recordedAt(occurredAt)
                .eventData(payloadJson)
                .notes(command.notes())
                .prevHash(prevHash)
                .build();
        cultivationEventService.save(harvestEvent);

        String outboxPayloadJson = buildBesuOutboxPayload(batchIdHash, harvestEvent.getId(), eventHash, prevHash, payloadMap);
        String besuTxHash = null;
        Long besuBlockNumber = null;
        String explorerUrl = null;

        try {
            besuTxHash = besuClient.sendTransaction(outboxPayloadJson);
            explorerUrl = blockchainConfig != null
                    ? blockchainConfig.privateTxUrl(besuTxHash)
                    : "http://localhost:8545/tx/" + besuTxHash;
            try {
                besuBlockNumber = besuClient.getCurrentBlockNumber();
            } catch (Exception blockEx) {
                System.err.println("Besu block number lookup warning after harvest tx " + besuTxHash + ": " + blockEx.getMessage());
            }
        } catch (Exception besuEx) {
            System.err.println("Besu anchoring error during harvest: " + besuEx.getMessage());
        }

        if (besuTxHash != null && ledgerRecordService != null && harvestEvent.getId() != null) {
            LedgerRecord ledgerRecord = LedgerRecord.builder()
                    .event(harvestEvent)
                    .blockchainHash(eventHash)
                    .transactionId(besuTxHash)
                    .blockNumber(besuBlockNumber)
                    .confirmedAt(now)
                    .build();
            ledgerRecord.applyStatus(LedgerRecordStatus.CONFIRMED);
            ledgerRecordService.persist(ledgerRecord);
        }

        OutboxEvent outbox = OutboxEvent.builder()
                .batchIdHash(batchIdHash)
                .seq(nextSeq)
                .targetChain(OutboxTarget.PRIVATE)
                .payload(outboxPayloadJson)
                .status(besuTxHash != null ? OutboxEvent.OutboxStatus.SUCCESS : OutboxEvent.OutboxStatus.PENDING)
                .processedAt(besuTxHash != null ? now : null)
                .retryCount(besuTxHash != null ? 1 : 0)
                .build();
        outboxEventService.persist(outbox);

        AuditLog auditLog = AuditLog.builder()
                .actor(actor)
                .action("BATCH_HARVEST")
                .entityType("batches")
                .entityId(batch.getId())
                .changes(toJson(Map.of(
                        "actualHarvestDate", occurredAt,
                        "estimatedQuantity", Optional.ofNullable(command.estimatedQuantity()).orElse(0),
                        "besuTxHash", Optional.ofNullable(besuTxHash).orElse("PENDING_OUTBOX"),
                        "status", BatchStatus.HARVESTED.name()
                )))
                .ipAddress(command.clientIp())
                .timestamp(now)
                .build();
        auditLogService.persist(auditLog);

        String message = besuTxHash != null
                ? "Thu hoạch lô thành công và đã neo giao dịch lên Besu Private Blockchain"
                : "Thu hoạch lô thành công; giao dịch đang xếp hàng Outbox để neo lên Besu Private Blockchain";

        return new HarvestResult(
                batch,
                command.estimatedQuantity(),
                command.area(),
                eventHash,
                besuTxHash,
                besuBlockNumber,
                explorerUrl,
                message
        );
    }

    private record QcThresholds(
            double minBrix,
            double maxBrix,
            double minWeight,
            double maxWeight,
            Double toleranceMinBrix,
            Double toleranceMaxBrix,
            Double toleranceMinWeight,
            Double toleranceMaxWeight
    ) {
        boolean isBrixPass(double value) {
            return value >= minBrix && value <= maxBrix;
        }

        boolean isWeightPass(double value) {
            return value >= minWeight && value <= maxWeight;
        }

        boolean isBrixWithinTolerance(double value) {
            double low = toleranceMinBrix != null ? toleranceMinBrix : minBrix;
            double high = toleranceMaxBrix != null ? toleranceMaxBrix : maxBrix;
            return value >= low && value <= high;
        }

        boolean isWeightWithinTolerance(double value) {
            double low = toleranceMinWeight != null ? toleranceMinWeight : minWeight;
            double high = toleranceMaxWeight != null ? toleranceMaxWeight : maxWeight;
            return value >= low && value <= high;
        }

        String formatBrixRange() {
            return minBrix + " - " + maxBrix + " °Bx";
        }

        String formatWeightRange() {
            return minWeight + " - " + maxWeight + " kg";
        }

        String formatToleranceBrixRange() {
            if (toleranceMinBrix == null && toleranceMaxBrix == null) {
                return null;
            }
            double low = toleranceMinBrix != null ? toleranceMinBrix : minBrix;
            double high = toleranceMaxBrix != null ? toleranceMaxBrix : maxBrix;
            return low + " - " + high + " °Bx";
        }

        String formatToleranceWeightRange() {
            if (toleranceMinWeight == null && toleranceMaxWeight == null) {
                return null;
            }
            double low = toleranceMinWeight != null ? toleranceMinWeight : minWeight;
            double high = toleranceMaxWeight != null ? toleranceMaxWeight : maxWeight;
            return low + " - " + high + " kg";
        }
    }

    private QcThresholds resolveThresholds(Variety variety) {
        double minBrix = Optional.ofNullable(variety)
                .map(Variety::getMinBrix)
                .map(BigDecimal::doubleValue)
                .orElse(DEFAULT_MIN_BRIX);
        double maxBrix = Optional.ofNullable(variety)
                .map(Variety::getMaxBrix)
                .map(BigDecimal::doubleValue)
                .orElse(minBrix > DEFAULT_MAX_BRIX ? SAMPLE_MAX_BRIX : DEFAULT_MAX_BRIX);
        double minWeight = Optional.ofNullable(variety)
                .map(Variety::getMinWeight)
                .map(BigDecimal::doubleValue)
                .orElse(DEFAULT_MIN_WEIGHT);
        double maxWeight = Optional.ofNullable(variety)
                .map(Variety::getMaxWeight)
                .map(BigDecimal::doubleValue)
                .orElse(minWeight > DEFAULT_MAX_WEIGHT ? SAMPLE_MAX_WEIGHT : DEFAULT_MAX_WEIGHT);
        Double toleranceMinBrix = Optional.ofNullable(variety)
                .map(Variety::getToleranceMinBrix)
                .map(BigDecimal::doubleValue)
                .orElse(null);
        Double toleranceMaxBrix = Optional.ofNullable(variety)
                .map(Variety::getToleranceMaxBrix)
                .map(BigDecimal::doubleValue)
                .orElse(null);
        Double toleranceMinWeight = Optional.ofNullable(variety)
                .map(Variety::getToleranceMinWeight)
                .map(BigDecimal::doubleValue)
                .orElse(null);
        Double toleranceMaxWeight = Optional.ofNullable(variety)
                .map(Variety::getToleranceMaxWeight)
                .map(BigDecimal::doubleValue)
                .orElse(null);
        return new QcThresholds(
                minBrix, maxBrix, minWeight, maxWeight,
                toleranceMinBrix, toleranceMaxBrix, toleranceMinWeight, toleranceMaxWeight);
    }

    private int countPassingSamples(List<Double> brixSamples, List<Double> weightSamples, QcThresholds thresholds) {
        int passed = 0;
        for (int i = 0; i < brixSamples.size(); i++) {
            double b = brixSamples.get(i);
            double w = weightSamples.get(i);
            if (thresholds.isBrixPass(b) && thresholds.isWeightPass(w)) {
                passed++;
            }
        }
        return passed;
    }

    private QcAssessment evaluateQc(EvaluateQcParam evalParam) {
        Batch batch = evalParam.batch();
        List<CultivationEvent> events = evalParam.events();
        QcRecordCommand command = evalParam.command();
        int currentAttempt = evalParam.currentAttempt();
        double avgBrix = evalParam.avgBrix();
        double avgWeight = evalParam.avgWeight();

        int minIsolationDays = Optional.ofNullable(batch.getVariety())
                .map(Variety::getMinIsolationDays)
                .orElse(DEFAULT_MIN_ISOLATION_DAYS);
        int growthCycleDays = Optional.ofNullable(batch.getVariety())
                .map(Variety::getGrowthCycleDays)
                .filter(d -> d > 0)
                .orElse(DEFAULT_GROWTH_CYCLE_DAYS);
        QcThresholds thresholds = resolveThresholds(batch.getVariety());

        LocalDate startDate = resolveStartDate(batch, events);
        Long expectedHarvestMs = batch.getExpectedHarvestDate() != null
                ? batch.getExpectedHarvestDate()
                : (startDate != null
                ? startDate.plusDays(growthCycleDays).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                : null);
        Long daysSinceSowing = startDate != null ? ChronoUnit.DAYS.between(startDate, LocalDate.now()) : null;

        boolean brixPass = thresholds.isBrixPass(avgBrix);
        boolean weightPass = thresholds.isWeightPass(avgWeight);

        Optional<CultivationEvent> isolationEventOpt = events.stream()
                .filter(e -> e.getEventType() == EventType.POLLINATION_ISOLATION)
                .filter(e -> e.getStatus() != EventChainStatus.SUPERSEDED)
                .filter(e -> e.getReviewStatus() != EventReviewStatus.REJECTED)
                .reduce((first, second) -> second);

        if (isolationEventOpt.isEmpty()) {
            Map<String, Object> criteriaEval = buildCriteriaEvaluation(avgBrix, brixPass, avgWeight, weightPass,
                    thresholds, minIsolationDays, null, null, false,
                    startDate, expectedHarvestMs, daysSinceSowing, growthCycleDays, false, "ENGINEER");

            if (Boolean.TRUE.equals(command.passed())) {
                return new QcAssessment(
                        true,
                        QcRecordStatus.QC_PASSED,
                        null,
                        0,
                        null,
                        minIsolationDays,
                        "Kỹ sư xác nhận QC Đạt (Lô chưa ghi nhận sự kiện cách ly, kỹ sư xác nhận đạt yêu cầu chất lượng). Lô sẵn sàng thu hoạch.",
                        false,
                        expectedHarvestMs,
                        daysSinceSowing,
                        criteriaEval
                );
            }

            return new QcAssessment(
                    false,
                    QcRecordStatus.PENDING_REVIEW,
                    "WAITING_ADMIN_ISOLATION_APPROVAL",
                    null,
                    null,
                    minIsolationDays,
                    "Chưa có sự kiện ngừng phân cách ly; kết quả QC đang chờ kiểm duyệt",
                    false,
                    expectedHarvestMs,
                    daysSinceSowing,
                    criteriaEval
            );
        }

        CultivationEvent isolationEvent = isolationEventOpt.get();
        LocalDate isolationDate = resolveIsolationDate(isolationEvent);
        LocalDate harvestDate = resolveHarvestDate(command.harvestDate(), events, batch);

        long actualIsolationDays = Math.max(0, ChronoUnit.DAYS.between(isolationDate, harvestDate));
        int deficit = (int) Math.max(0, minIsolationDays - actualIsolationDays);
        boolean quarantinePass = deficit == 0;

        boolean systemSuggestedPassed = brixPass && weightPass && quarantinePass;

        Map<String, Object> criteriaEval = buildCriteriaEvaluation(avgBrix, brixPass, avgWeight, weightPass,
                thresholds, minIsolationDays, actualIsolationDays, deficit, quarantinePass,
                startDate, expectedHarvestMs, daysSinceSowing, growthCycleDays, systemSuggestedPassed, "ENGINEER");

        if (deficit > 0) {
            if (Boolean.TRUE.equals(command.passed())) {
                return new QcAssessment(
                        true,
                        QcRecordStatus.QC_PASSED,
                        null,
                        deficit,
                        actualIsolationDays,
                        minIsolationDays,
                        "Kỹ sư xác nhận QC Đạt (Thời gian cách ly thực tế: " + actualIsolationDays + "/" + minIsolationDays + " ngày; kỹ sư phê duyệt đạt chất lượng). Lô sẵn sàng thu hoạch.",
                        systemSuggestedPassed,
                        expectedHarvestMs,
                        daysSinceSowing,
                        criteriaEval
                );
            }
            return new QcAssessment(
                    false,
                    QcRecordStatus.REJECTED,
                    "QUARANTINE_NOT_MET:DEFICIT_" + deficit,
                    deficit,
                    actualIsolationDays,
                    minIsolationDays,
                    "Thời gian cách ly chưa đủ (" + deficit + " ngày còn thiếu so với quy định tối thiểu " + minIsolationDays + " ngày). Lô bị hủy và không được thu hoạch.",
                    false,
                    expectedHarvestMs,
                    daysSinceSowing,
                    criteriaEval
            );
        }
        if (!Boolean.TRUE.equals(command.passed())) {
            boolean maxExceeded = currentAttempt >= 3;
            return new QcAssessment(
                    false,
                    maxExceeded ? QcRecordStatus.REJECTED : QcRecordStatus.FAILED,
                    "QUALITY_NOT_MET",
                    0,
                    actualIsolationDays,
                    minIsolationDays,
                    maxExceeded ? "Đã hết 3 lần QC vẫn không đạt chất lượng; lô bị hủy."
                            : "Kỹ sư đánh giá không đạt chất lượng (Lần " + currentAttempt + "/3). Cho phép QC lại.",
                    systemSuggestedPassed,
                    expectedHarvestMs,
                    daysSinceSowing,
                    criteriaEval
            );
        }

        return new QcAssessment(
                true,
                QcRecordStatus.QC_PASSED,
                null,
                0,
                actualIsolationDays,
                minIsolationDays,
                "QC trước thu hoạch ĐẠT (Gợi ý hệ thống: " + (systemSuggestedPassed ? "Đạt" : "Cần xem xét") + ", Kỹ sư quyết định: Đạt). Lô sẵn sàng thu hoạch.",
                systemSuggestedPassed,
                expectedHarvestMs,
                daysSinceSowing,
                criteriaEval
        );
    }

    private LocalDate resolveIsolationDate(CultivationEvent isolationEvent) {
        Map<String, Object> payload = fromJson(
                isolationEvent.getEventData(),
                new TypeReference<Map<String, Object>>() {}
        );
        if (payload != null) {
            Object dataObj = payload.get("data");
            if (dataObj instanceof Map<?, ?> dataMap) {
                LocalDate stoppedDate = parseLocalDate(dataMap.get("stoppedAt"));
                if (stoppedDate != null) {
                    return stoppedDate;
                }
            }
            LocalDate occurredDate = parseLocalDate(payload.get("occurredAt"));
            if (occurredDate != null) {
                return occurredDate;
            }
        }
        Long isolationEpoch = Optional.ofNullable(isolationEvent.getRecordedAt())
                .orElse(isolationEvent.getCreatedAt());
        if (isolationEpoch != null) {
            return LocalDate.ofInstant(Instant.ofEpochMilli(isolationEpoch), ZoneId.systemDefault());
        }
        return LocalDate.now();
    }

    private LocalDate parseLocalDate(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number number) {
            return LocalDate.ofInstant(Instant.ofEpochMilli(number.longValue()), ZoneId.systemDefault());
        }
        if (raw instanceof String str) {
            String trimmed = str.trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            try {
                return LocalDate.ofInstant(Instant.parse(trimmed), ZoneId.systemDefault());
            } catch (DateTimeParseException ignored) {
            }
            try {
                return OffsetDateTime.parse(trimmed).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate();
            } catch (DateTimeParseException ignored) {
            }
            try {
                return LocalDateTime.parse(trimmed).toLocalDate();
            } catch (DateTimeParseException ignored) {
            }
            try {
                return LocalDate.parse(trimmed);
            } catch (DateTimeParseException ignored) {
            }
            try {
                long epochMs = Long.parseLong(trimmed);
                return LocalDate.ofInstant(Instant.ofEpochMilli(epochMs), ZoneId.systemDefault());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    private LocalDate resolveStartDate(Batch batch, List<CultivationEvent> events) {
        if (batch.getStartDate() != null) {
            return LocalDate.ofInstant(Instant.ofEpochMilli(batch.getStartDate()), ZoneId.systemDefault());
        }
        return events.stream()
                .filter(e -> e.getEventType() == EventType.SOWING)
                .findFirst()
                .map(e -> Optional.ofNullable(e.getRecordedAt()).orElse(e.getCreatedAt()))
                .map(epoch -> LocalDate.ofInstant(Instant.ofEpochMilli(epoch), ZoneId.systemDefault()))
                .orElse(null);
    }

    private Map<String, Object> buildCriteriaEvaluation(double avgBrix, boolean brixPass,
                                                         double avgWeight, boolean weightPass,
                                                         QcThresholds thresholds,
                                                         int requiredQuarantineDays, Long actualQuarantineDays,
                                                         Integer deficitDays, boolean quarantinePass,
                                                         LocalDate startDate, Long expectedHarvestMs,
                                                         Long daysSinceSowing, int growthCycleDays,
                                                         boolean systemSuggestedPassed, String decisionRole) {
        Map<String, Object> criteria = new LinkedHashMap<>();

        Map<String, Object> brixEval = new LinkedHashMap<>();
        brixEval.put("avgBrix", avgBrix);
        brixEval.put("minBrix", thresholds.minBrix());
        brixEval.put("maxBrix", thresholds.maxBrix());
        brixEval.put("standardRange", thresholds.formatBrixRange());
        brixEval.put("passed", brixPass);
        if (thresholds.formatToleranceBrixRange() != null) {
            brixEval.put("toleranceMinBrix", thresholds.toleranceMinBrix());
            brixEval.put("toleranceMaxBrix", thresholds.toleranceMaxBrix());
            brixEval.put("toleranceRange", thresholds.formatToleranceBrixRange());
            brixEval.put("withinTolerance", thresholds.isBrixWithinTolerance(avgBrix));
        }
        criteria.put("brix", brixEval);

        Map<String, Object> weightEval = new LinkedHashMap<>();
        weightEval.put("avgWeightKg", avgWeight);
        weightEval.put("minWeight", thresholds.minWeight());
        weightEval.put("maxWeight", thresholds.maxWeight());
        weightEval.put("standardRange", thresholds.formatWeightRange());
        weightEval.put("passed", weightPass);
        if (thresholds.formatToleranceWeightRange() != null) {
            weightEval.put("toleranceMinWeight", thresholds.toleranceMinWeight());
            weightEval.put("toleranceMaxWeight", thresholds.toleranceMaxWeight());
            weightEval.put("toleranceRange", thresholds.formatToleranceWeightRange());
            weightEval.put("withinTolerance", thresholds.isWeightWithinTolerance(avgWeight));
        }
        criteria.put("weight", weightEval);
        criteria.put("quarantine", Map.of(
                "requiredDays", requiredQuarantineDays,
                "actualDays", actualQuarantineDays != null ? String.valueOf(actualQuarantineDays) : "CHƯA_CÓ_SỰ_KIỆN_NGỪNG_PHÂN",
                "deficitDays", deficitDays != null ? deficitDays : 0,
                "passed", quarantinePass
        ));
        criteria.put("harvestProjection", Map.of(
                "startDate", startDate != null ? startDate.toString() : "N/A",
                "expectedHarvestDate", expectedHarvestMs != null
                        ? LocalDate.ofInstant(Instant.ofEpochMilli(expectedHarvestMs), ZoneId.systemDefault()).toString()
                        : "N/A",
                "daysSinceSowing", daysSinceSowing != null ? daysSinceSowing : 0,
                "standardGrowthDays", growthCycleDays
        ));
        criteria.put("systemSuggestedPassed", systemSuggestedPassed);
        criteria.put("finalDecisionBy", decisionRole);
        return criteria;
    }

    private void validateEngineerPermission(Batch batch, User actor) {
        boolean isAdmin = actor.getRoles().stream().anyMatch(r -> r.getRoleName() == RoleEnum.ADMIN);
        boolean isEngineer = actor.getRoles().stream().anyMatch(r -> r.getRoleName() == RoleEnum.ENGINEER);
        boolean isQualityControl = actor.getRoles().stream()
                .anyMatch(r -> r.getRoleName() == RoleEnum.QUALITY_CONTROL);

        if (!isAdmin && !isEngineer && !isQualityControl) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }

        if (isAdmin || isQualityControl) {
            return;
        }

        if (!batch.isOwnedByEngineer(actor.getId())) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }
    }

    private void validateHarvestPermission(Batch batch, User actor) {
        boolean isAdmin = actor.getRoles().stream().anyMatch(r -> r.getRoleName() == RoleEnum.ADMIN);
        boolean isEngineer = actor.getRoles().stream().anyMatch(r -> r.getRoleName() == RoleEnum.ENGINEER);
        boolean isWorker = actor.getRoles().stream().anyMatch(r -> r.getRoleName() == RoleEnum.FARMER);

        if (!isAdmin && !isEngineer && !isWorker) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }

        if (isAdmin) {
            return;
        }

        if (isEngineer) {
            if (!batch.isOwnedByEngineer(actor.getId())) {
                throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
            }
            return;
        }

        boolean isAssigned = batchService.isAssigned(batch.getId(), actor.getId());
        if (!isAssigned) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }
    }

    private void supersedePreviousQcRecordsAndEvents(List<CultivationEvent> events, Long batchId) {
        events.stream()
                .filter(ev -> ev.getEventType() == EventType.QC
                        && (ev.getStatus() == EventChainStatus.CONFIRMED || ev.getStatus() == EventChainStatus.PENDING))
                .forEach(ev -> {
                    ev.setStatus(EventChainStatus.SUPERSEDED);
                    cultivationEventService.save(ev);
                });

        qcRecordService.findByBatchId(batchId).stream()
                .filter(qr -> qr.getStatus() != QcRecordStatus.SUPERSEDED)
                .forEach(qr -> {
                    qr.applyStatus(QcRecordStatus.SUPERSEDED);
                    qcRecordService.merge(qr);
                });
    }

    private Map<String, Object> buildQcPayload(EvaluateQcParam evalParam, QcAssessment assessment,
                                               String actorRef, long now) {
        Map<String, Object> payloadMap = new LinkedHashMap<>();
        payloadMap.put("schemaVersion", "1.0");
        payloadMap.put("eventType", "QC");
        payloadMap.put("batchCode", Optional.ofNullable(evalParam.batch().getBatchCode()).orElse(""));
        payloadMap.put("occurredAt", Optional.ofNullable(evalParam.command().occurredAt()).orElse(now));
        payloadMap.put("actorRef", actorRef);

        Map<String, Object> dataMap = new LinkedHashMap<>();
        dataMap.put("brixSamples", evalParam.command().brixSamples());
        dataMap.put("weightSamples", evalParam.command().weightSamples());
        dataMap.put("avgBrix", evalParam.avgBrix());
        dataMap.put("avgWeightKg", evalParam.avgWeight());
        dataMap.put("passed", assessment.passed());
        dataMap.put("status", assessment.status());
        dataMap.put("failureReason", assessment.failureReason());
        dataMap.put("attemptNumber", evalParam.currentAttempt());
        dataMap.put("quarantineDaysActual", assessment.actualIsolationDays());
        dataMap.put("quarantineDaysRequired", assessment.requiredIsolationDays());
        dataMap.put("quarantineDaysDeficit", assessment.deficitDays());
        dataMap.put("systemSuggestedPassed", assessment.systemSuggestedPassed());
        dataMap.put("expectedHarvestDate", assessment.expectedHarvestDate());
        dataMap.put("daysSinceSowing", assessment.daysSinceSowing());
        dataMap.put("criteriaEvaluation", assessment.criteriaEvaluation());
        dataMap.put("notes", Optional.ofNullable(evalParam.command().notes()).orElse(""));
        payloadMap.put("data", dataMap);
        payloadMap.put("attachments", Optional.ofNullable(evalParam.command().photoHashes()).orElse(List.of()));

        return payloadMap;
    }

    private LocalDate resolveHarvestDate(Long inputEpochMs, List<CultivationEvent> events, Batch batch) {
        if (inputEpochMs != null) {
            return LocalDate.ofInstant(Instant.ofEpochMilli(inputEpochMs), ZoneId.systemDefault());
        }

        return events.stream()
                .filter(e -> e.getEventType() == EventType.HARVEST && e.getRecordedAt() != null)
                .findFirst()
                .map(e -> LocalDate.ofInstant(Instant.ofEpochMilli(e.getRecordedAt()), ZoneId.systemDefault()))
                .orElseGet(() -> batch.getActualHarvestDate() != null
                        ? LocalDate.ofInstant(Instant.ofEpochMilli(batch.getActualHarvestDate()), ZoneId.systemDefault())
                        : LocalDate.now());
    }

    private String resolvePrevHash(Long batchId) {
        if (batchId == null || cultivationEventService == null) {
            return MerkleHashUtil.ZERO_HASH;
        }
        Optional<CultivationEvent> latest = cultivationEventService.findTopByBatchIdOrderBySeqDesc(batchId);
        if (latest == null) {
            return MerkleHashUtil.ZERO_HASH;
        }
        return latest
                .map(CultivationEvent::getEventData)
                .map(CanonicalJsonUtil::hashJson)
                .orElse(MerkleHashUtil.ZERO_HASH);
    }

    private static String buildBesuOutboxPayload(String batchIdHash, Long eventId, String eventHash,
                                                String prevHash, Map<String, Object> payloadMap) {
        Map<String, Object> outboxMap = new LinkedHashMap<>();
        outboxMap.put("batchId", batchIdHash);
        if (eventId != null) {
            outboxMap.put("eventId", eventId);
        }
        outboxMap.put("eventHash", eventHash);
        outboxMap.put("prevHash", prevHash != null ? prevHash : MerkleHashUtil.ZERO_HASH);
        outboxMap.put("payload", CanonicalJsonUtil.sortMap(payloadMap));
        return CanonicalJsonUtil.toCanonicalJson(outboxMap);
    }

    private static String toJson(Object obj) {
        if (obj == null) return null;
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception e) {
            throw new RuntimeException("Lỗi chuyển đổi dữ liệu sang JSON: " + e.getMessage(), e);
        }
    }

    private static <T> T fromJson(String json, TypeReference<T> ref) {
        if (json == null || json.isBlank()) return null;
        try {
            return MAPPER.readValue(json, ref);
        } catch (Exception e) {
            return null;
        }
    }
}
