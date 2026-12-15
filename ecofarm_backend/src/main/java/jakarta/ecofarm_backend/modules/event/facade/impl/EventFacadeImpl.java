package jakarta.ecofarm_backend.modules.event.facade.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.dto.request.EventPageCriteria;
import jakarta.ecofarm_backend.common.dto.request.PageCriteria;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.common.enums.BatchEvent;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.LedgerRecordStatus;
import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.enums.TaskStatus;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.common.exception.UnprocessableEntityException;
import jakarta.ecofarm_backend.common.util.CanonicalJsonUtil;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.BatchAssignment;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.BatchTask;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.LedgerRecord;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Variety;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.BatchTaskService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.EventSchemaService;
import jakarta.ecofarm_backend.infrastructure.service.LedgerRecordService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.infrastructure.service.VarietyService;
import jakarta.ecofarm_backend.modules.event.dto.AmendEventRequest;
import jakarta.ecofarm_backend.modules.event.dto.CreateEventRequest;
import jakarta.ecofarm_backend.modules.event.dto.EventRecordCommand;
import jakarta.ecofarm_backend.modules.event.dto.EventResponse;
import jakarta.ecofarm_backend.modules.event.dto.ReassignApproverRequest;
import jakarta.ecofarm_backend.modules.event.dto.RejectEventRequest;
import jakarta.ecofarm_backend.modules.event.facade.EventFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class EventFacadeImpl implements EventFacade {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String GENESIS_PREV_HASH = "0x" + "0".repeat(64);
    private static final int DEFAULT_MIN_ISOLATION_DAYS = 15;
    private static final EnumSet<BatchStatus> FERTILIZABLE_STAGES = EnumSet.range(BatchStatus.SEEDED, BatchStatus.SWEETENING);
    private static final EnumSet<BatchStatus> ACTIVE_CULTIVATION_STAGES = EnumSet.range(BatchStatus.SEEDED, BatchStatus.SAMPLE_TESTING);
    private static final EnumSet<BatchStatus> LATE_CULTIVATION_STAGES = EnumSet.of(
            BatchStatus.SWEETENING, BatchStatus.QUARANTINE, BatchStatus.SAMPLE_TESTING
    );
    private static final EnumSet<EventType> NON_AMENDABLE_TYPES = EnumSet.of(
            EventType.TASK_ASSIGNED, EventType.EVENT_APPROVED, EventType.EVENT_REJECTED, EventType.QC, EventType.HARVEST
    );
    private enum TaskTypeLabel {
        SOWING("Xuống giống"),
        POLLINATION("Thụ phấn"),
        IRRIGATE("Tưới nước"),
        FERTILIZE_IRRIGATE("Bón phân"),
        SPRAY_PESTICIDE("Phun thuốc"),
        PRUNE_SHOOTS("Tỉa chồi"),
        POLLINATION_ISOLATION("Cách li"),
        GROWTH_MILESTONE("Ra lá"),
        VINE_TRAINING("Quấn dây"),
        TOPPING_PRUNING("Bấm ngọn"),
        FLOWER_SELECTION("Tuyển bông"),
        FRUIT_SELECTION("Tuyển trái"),
        NETTING("Lên lưới"),
        SWEETENING_START("Bắt đầu tạo ngọt"),
        NOTE("Ghi chú"),
        START_SAMPLE_TESTING("Bắt đầu lấy mẫu kiểm định"),
        HARVEST("Thu hoạch");

        private final String label;

        TaskTypeLabel(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public static String translate(String key) {
            try {
                return TaskTypeLabel.valueOf(key).getLabel();
            } catch (IllegalArgumentException e) {
                return key;
            }
        }
    }

    private enum PollinationMethodLabel {
        manual("Thủ công"),
        bee("Ong thụ phấn");

        private final String label;

        PollinationMethodLabel(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public static String translate(String key) {
            try {
                return PollinationMethodLabel.valueOf(key).getLabel();
            } catch (IllegalArgumentException e) {
                return key;
            }
        }
    }

    private enum GrowthStageLabel {
        TWO_LEAVES("2 lá thật"),
        SIX_LEAVES("6 lá thật");

        private final String label;

        GrowthStageLabel(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public static String translate(String key) {
            try {
                return GrowthStageLabel.valueOf(key).getLabel();
            } catch (IllegalArgumentException e) {
                return key;
            }
        }
    }

    @Inject
    private BatchService batchService;

    @Inject
    private BatchTaskService batchTaskService;

    @Inject
    private CultivationEventService cultivationEventService;

    @Inject
    private OutboxEventService outboxEventService;

    @Inject
    private EventSchemaService eventSchemaService;

    @Inject
    private UserService userService;

    @Inject
    private CurrentUserUtil currentUser;

    @Inject
    private BesuClient besuClient;

    @Inject
    private LedgerRecordService ledgerRecordService;

    @Inject
    private VarietyService varietyService;

    @Override
    @Transactional
    public CultivationEvent record(EventRecordCommand command) {
        Long batchId = command.getBatchId();
        EventType type = command.getEventType();
        Long occurredAt = command.getOccurredAt();
        Map<String, Object> data = command.getData();
        Long actorId = command.getActorId();
        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }

        BatchStatus status = batch.getStatus() == null ? BatchStatus.DRAFT : batch.getStatus();
        if (status.isLocked()) {
            throw new ConflictException(ErrorCode.BATCH_LOCKED);
        }

        long now = System.currentTimeMillis();
        long effectiveOccurredAt = occurredAt == null ? now : occurredAt;
        if (effectiveOccurredAt > now) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID);
        }

        List<String> errors = eventSchemaService.validate(type, data);
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_SCHEMA_INVALID, errors);
        }

        String prevHash = resolvePrevHash(batchId);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schemaVersion", command.getSchemaVersion() == null ? 1 : command.getSchemaVersion());
        payload.put("eventType", type.name());
        payload.put("batchCode", batch.getBatchCode());
        payload.put("occurredAt", effectiveOccurredAt);
        payload.put("actorRef", "U" + actorId);
        payload.put("prevHash", prevHash);
        if (command.getAmendsEventId() != null) {
            payload.put("amendsEventId", command.getAmendsEventId());
        }
        if (command.getAmendReason() != null) {
            payload.put("amendReason", command.getAmendReason().name());
        }
        payload.put("data", data == null ? new LinkedHashMap<>() : data);

        String json = CanonicalJsonUtil.toCanonicalJson(payload);
        String hash = CanonicalJsonUtil.hashJson(json);
        String batchIdHash = org.web3j.crypto.Hash.sha3String(batch.getBatchCode());
        int seq = outboxEventService.findNextSeqByBatchIdHash(batchIdHash);

        CultivationEvent event = CultivationEvent.builder()
                .batch(batch)
                .seq(seq)
                .eventType(type)
                .status(EventChainStatus.PENDING)
                .reviewStatus(EventReviewStatus.UNREVIEWED)
                .recordedBy(userService.findById(actorId).orElse(null))
                .recordedAt(now)
                .amendsEvent(command.getAmendsEventId() == null ? null
                        : cultivationEventService.findById(command.getAmendsEventId()).orElse(null))
                .eventData(json)
                .notes(command.getNotes())
                .prevHash(prevHash)
                .build();
        cultivationEventService.save(event);

        String outboxJson = buildOutboxPayload(batchIdHash, event.getId(), hash, prevHash, payload);
        OutboxEvent outbox = OutboxEvent.builder()
                .batchIdHash(batchIdHash)
                .seq(seq)
                .targetChain(command.getTargetChain() == null ? OutboxTarget.PRIVATE : command.getTargetChain())
                .payload(outboxJson)
                .status(OutboxEvent.OutboxStatus.PENDING)
                .retryCount(0)
                .build();
        outboxEventService.persist(outbox);

        return event;
    }

    @Override
    @Transactional
    public BaseResponse<EventResponse> createEvent(Long batchId, CreateEventRequest request) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        requireBatchAccess(principal, batch);

        BatchStatus status = batch.getStatus() == null ? BatchStatus.DRAFT : batch.getStatus();
        if (status.isLocked()) {
            throw new ConflictException(ErrorCode.BATCH_LOCKED);
        }

        long now = System.currentTimeMillis();
        long occurredAt = parseOccurredAt(request.getOccurredAt(), now);
        if (occurredAt > now) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID);
        }

        EventType type = request.getEventType();
        List<String> schemaErrors = eventSchemaService.validate(type, request.getData());
        if (!schemaErrors.isEmpty()) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_SCHEMA_INVALID, schemaErrors);
        }

        validateStageForCreation(type, batch);
        validateOrdering(type, request.getData(), batch, occurredAt);

        CultivationEvent event = record(EventRecordCommand.builder()
                .batchId(batchId)
                .eventType(type)
                .occurredAt(occurredAt)
                .data(request.getData())
                .notes(request.getNotes())
                .actorId(principal.getId())
                .schemaVersion(request.getSchemaVersion())
                .targetChain(OutboxTarget.PRIVATE)
                .build());

        if (principal.hasRole(RoleEnum.ENGINEER.name())) {
            event.setReviewStatus(EventReviewStatus.APPROVED);
            event.setStatus(EventChainStatus.CONFIRMED);
            event.setReviewedBy(userService.findById(principal.getId()).orElse(null));
            event.setReviewedAt(now);
            cultivationEventService.save(event);
        }

        advanceBatchStage(type, batch, occurredAt);
        if (type == EventType.POLLINATION) {
            recalculateExpectedHarvestDate(batch, occurredAt);
        }

        return BaseResponse.build(toResponse(event));
    }

    @Override
    public BaseResponse<CursorPageResponse<EventResponse>> findEvents(Long batchId, Long lastIndex, EventReviewStatus reviewStatus) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        requireBatchAccess(principal, batch);

        Long cursor = lastIndex == null || lastIndex <= 0 ? null : lastIndex;
        EventPageCriteria criteria = EventPageCriteria.builder()
                .batchId(batchId)
                .lastIndex(cursor)
                .reviewStatus(reviewStatus)
                .limit(PageCriteria.LENGTH + 1)
                .build();
        List<CultivationEvent> rows = cultivationEventService.findPage(criteria);
        boolean hasMore = rows.size() > PageCriteria.LENGTH;
        List<CultivationEvent> page = hasMore ? rows.subList(0, PageCriteria.LENGTH) : rows;
        Long nextIndex = page.isEmpty() ? null : page.get(page.size() - 1).getId();
        List<EventResponse> content = page.stream().map(this::toResponse).toList();
        return BaseResponse.build(new CursorPageResponse<>(content, nextIndex, hasMore));
    }

    @Override
    public BaseResponse<CursorPageResponse<EventResponse>> findReviewQueue(Long lastIndex, Long greenhouseId, EventReviewStatus reviewStatus) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        requireEngineer(principal);

        EventReviewStatus filter = reviewStatus == null ? EventReviewStatus.UNREVIEWED : reviewStatus;
        Long cursor = lastIndex == null || lastIndex <= 0 ? null : lastIndex;
        Long ownerEngineerId = principal.hasRole(RoleEnum.ADMIN.name()) ? null : principal.getId();
        EventPageCriteria criteria = EventPageCriteria.builder()
                .lastIndex(cursor)
                .reviewStatus(filter)
                .excludeRecordedById(principal.getId())
                .ownerEngineerId(ownerEngineerId)
                .limit(PageCriteria.LENGTH + 1)
                .build();
        List<CultivationEvent> rows = cultivationEventService.findReviewPage(greenhouseId, criteria);
        boolean hasMore = rows.size() > PageCriteria.LENGTH;
        List<CultivationEvent> page = hasMore ? rows.subList(0, PageCriteria.LENGTH) : rows;
        Long nextIndex = page.isEmpty() ? null : page.get(page.size() - 1).getId();
        List<EventResponse> content = page.stream().map(this::toResponse).toList();
        return BaseResponse.build(new CursorPageResponse<>(content, nextIndex, hasMore));
    }

    @Override
    public BaseResponse<Long> countReviewQueue(Long greenhouseId, EventReviewStatus reviewStatus) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        requireEngineer(principal);

        EventReviewStatus filter = reviewStatus == null ? EventReviewStatus.UNREVIEWED : reviewStatus;
        Long ownerEngineerId = principal.hasRole(RoleEnum.ADMIN.name()) ? null : principal.getId();
        return BaseResponse.build(cultivationEventService.countReviewPage(greenhouseId, filter, principal.getId(), ownerEngineerId));
    }

    @Override
    public BaseResponse<EventResponse> findEvent(Long id) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        CultivationEvent event = loadEvent(id);
        requireBatchAccess(principal, event.getBatch());
        return BaseResponse.build(toResponse(event));
    }

    @Override
    @Transactional
    public BaseResponse<EventResponse> approve(Long id) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        requireEngineer(principal);
        CultivationEvent event = loadEvent(id);
        if (event.getReviewStatus() != EventReviewStatus.UNREVIEWED) {
            throw new ConflictException(ErrorCode.EVENT_ALREADY_REVIEWED);
        }
        if (event.getStatus() == EventChainStatus.SUPERSEDED) {
            throw new ConflictException(ErrorCode.EVENT_ALREADY_SUPERSEDED);
        }
        Batch batch = event.getBatch();
        ensureNotLocked(batch);
        approvalScope(event, principal, true);

        long now = System.currentTimeMillis();
        event.setReviewStatus(EventReviewStatus.APPROVED);
        event.setStatus(EventChainStatus.CONFIRMED);
        event.setReviewedBy(userService.findById(principal.getId()).orElse(null));
        event.setReviewedAt(now);
        cultivationEventService.save(event);

        String targetHash = CanonicalJsonUtil.hashJson(event.getEventData());
        createMetaEvent(batch, EventType.EVENT_APPROVED, targetHash, principal.getId(), now, OutboxTarget.PRIVATE);

        boolean linkedTask = batchTaskService.existsByCompletionEventId(event.getId());
        autoCompleteTaskForEvent(event, event.getRecordedBy(), principal, batch, now);
        if (!linkedTask) {
            Object occurredAtRaw = parsePayload(event.getEventData()).get("occurredAt");
            long occurredAt = occurredAtRaw instanceof Number n ? n.longValue() : event.getRecordedAt();
            advanceBatchStage(event.getEventType(), batch, occurredAt);
            if (event.getEventType() == EventType.POLLINATION) {
                recalculateExpectedHarvestDate(batch, occurredAt);
            }
        }

        return BaseResponse.build(toResponse(event));
    }

    @Override
    @Transactional
    public BaseResponse<EventResponse> reject(Long id, RejectEventRequest request) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        requireEngineer(principal);
        CultivationEvent event = loadEvent(id);
        if (event.getReviewStatus() != EventReviewStatus.UNREVIEWED) {
            throw new ConflictException(ErrorCode.EVENT_ALREADY_REVIEWED);
        }
        if (event.getStatus() == EventChainStatus.SUPERSEDED) {
            throw new ConflictException(ErrorCode.EVENT_ALREADY_SUPERSEDED);
        }
        Batch batch = event.getBatch();
        ensureNotLocked(batch);
        approvalScope(event, principal, true);

        long now = System.currentTimeMillis();
        String prevHash = resolvePrevHash(batch.getId());
        String targetHash = CanonicalJsonUtil.hashJson(event.getEventData());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("targetEventId", event.getId());
        data.put("targetEventHash", targetHash);
        data.put("reason", request.getReason());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schemaVersion", 1);
        payload.put("eventType", EventType.EVENT_REJECTED.name());
        payload.put("batchCode", batch.getBatchCode());
        payload.put("occurredAt", now);
        payload.put("actorRef", "U" + principal.getId());
        payload.put("prevHash", prevHash);
        payload.put("data", data);

        String json = CanonicalJsonUtil.toCanonicalJson(payload);
        String hash = CanonicalJsonUtil.hashJson(json);
        String batchIdHash = org.web3j.crypto.Hash.sha3String(batch.getBatchCode());
        int seq = outboxEventService.findNextSeqByBatchIdHash(batchIdHash);

        event.setReviewStatus(EventReviewStatus.REJECTED);
        event.setReviewedBy(userService.findById(principal.getId()).orElse(null));
        event.setReviewedAt(now);
        event.setNotes(request.getReason());
        cultivationEventService.save(event);

        CultivationEvent meta = CultivationEvent.builder()
                .batch(batch)
                .seq(seq)
                .eventType(EventType.EVENT_REJECTED)
                .status(EventChainStatus.CONFIRMED)
                .reviewStatus(EventReviewStatus.APPROVED)
                .recordedBy(event.getRecordedBy())
                .recordedAt(now)
                .eventData(json)
                .notes(request.getReason())
                .prevHash(prevHash)
                .build();
        cultivationEventService.save(meta);

        String outboxJson = buildOutboxPayload(batchIdHash, meta.getId(), hash, prevHash, payload);
        String txHash;
        Long blockNumber = null;
        try {
            txHash = besuClient.sendTransaction(outboxJson);
            try {
                blockNumber = besuClient.getCurrentBlockNumber();
            } catch (Exception ignored) {
            }
        } catch (Exception e) {
            throw new ConflictException(ErrorCode.ANCHOR_FAILED, List.of("Không thể ghi từ chối lên chuỗi riêng: " + e.getMessage()));
        }
        if (ledgerRecordService != null && meta.getId() != null) {
            LedgerRecord record = LedgerRecord.builder()
                    .event(meta)
                    .blockchainHash(hash)
                    .transactionId(txHash)
                    .blockNumber(blockNumber)
                    .confirmedAt(now)
                    .build();
            record.applyStatus(LedgerRecordStatus.CONFIRMED);
            ledgerRecordService.persist(record);
        }
        OutboxEvent outbox = OutboxEvent.builder()
                .batchIdHash(batchIdHash)
                .seq(seq)
                .targetChain(OutboxTarget.PRIVATE)
                .payload(outboxJson)
                .status(OutboxEvent.OutboxStatus.SUCCESS)
                .processedAt(now)
                .retryCount(0)
                .build();
        outboxEventService.persist(outbox);

        return BaseResponse.build(toResponse(event));
    }

    @Override
    @Transactional
    public BaseResponse<EventResponse> reassignApprover(Long id, ReassignApproverRequest request) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        requireAdmin(principal);
        CultivationEvent event = loadEvent(id);
        if (event.getReviewStatus() != EventReviewStatus.UNREVIEWED) {
            throw new ConflictException(ErrorCode.EVENT_ALREADY_REVIEWED);
        }
        User engineer = userService.findById(request.getEngineerId())
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));
        if (engineer.getRoles() == null || engineer.getRoles().stream().noneMatch(r -> r.getRoleName() == RoleEnum.ENGINEER)) {
            throw new ConflictException(ErrorCode.WORKER_INVALID_ROLE);
        }
        event.setPendingApprover(engineer);
        cultivationEventService.save(event);
        return BaseResponse.build(toResponse(event));
    }

    @Override
    @Transactional
    public BaseResponse<EventResponse> amend(Long id, AmendEventRequest request) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        requireEngineer(principal);
        CultivationEvent original = loadEvent(id);
        if (NON_AMENDABLE_TYPES.contains(original.getEventType())) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_SCHEMA_INVALID,
                    List.of("Không thể đính chính sự kiện hệ thống: " + original.getEventType()));
        }
        Batch batch = original.getBatch();
        ensureNotLocked(batch);
        requireBatchOwnerIfPresent(principal, batch);

        CultivationEvent superseded = cultivationEventService.findLatestAmendment(original.getId()).orElse(original);
        if (superseded.getStatus() == EventChainStatus.SUPERSEDED) {
            throw new ConflictException(ErrorCode.EVENT_ALREADY_SUPERSEDED);
        }
        if (superseded.getStatus() == EventChainStatus.CONFIRMED) {
            throw new ConflictException(ErrorCode.EVENT_ALREADY_REVIEWED,
                    List.of("Không thể sửa sự kiện đã ghi chuỗi"));
        }
        if (superseded.getReviewStatus() == EventReviewStatus.APPROVED
                || superseded.getReviewStatus() == EventReviewStatus.REJECTED) {
            throw new ConflictException(ErrorCode.EVENT_ALREADY_REVIEWED,
                    List.of("Không thể sửa sự kiện đã được duyệt hoặc từ chối"));
        }
        if (batchTaskService.findByCompletionEventId(original.getId()).isPresent()
                && original.getReviewStatus() != EventReviewStatus.UNREVIEWED) {
            throw new ConflictException(ErrorCode.EVENT_ALREADY_REVIEWED,
                    List.of("Không thể sửa công việc đã được duyệt"));
        }

        String trimmedNote = request.getNotes() == null || request.getNotes().isBlank()
                ? null : request.getNotes().trim();
        if (request.getAmendReason().requiresNote() && trimmedNote == null) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_SCHEMA_INVALID,
                    List.of("Vui lòng nhập ghi chú chi tiết cho lý do đính chính này"));
        }

        long now = System.currentTimeMillis();
        long occurredAt = parseOccurredAt(request.getOccurredAt(), now);
        if (occurredAt > now) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID);
        }

        List<String> errors = eventSchemaService.validate(original.getEventType(), request.getData());
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_SCHEMA_INVALID, errors);
        }

        CultivationEvent newEvent = record(EventRecordCommand.builder()
                .batchId(batch.getId())
                .eventType(original.getEventType())
                .occurredAt(occurredAt)
                .data(request.getData())
                .notes(trimmedNote)
                .actorId(principal.getId())
                .schemaVersion(1)
                .targetChain(OutboxTarget.BOTH)
                .amendsEventId(original.getId())
                .amendReason(request.getAmendReason())
                .build());
        newEvent.setAmendReason(request.getAmendReason());
        newEvent.setNotes(trimmedNote);
        newEvent.setReviewStatus(EventReviewStatus.APPROVED);
        newEvent.setStatus(EventChainStatus.CONFIRMED);
        newEvent.setReviewedBy(userService.findById(principal.getId()).orElse(null));
        newEvent.setReviewedAt(now);
        cultivationEventService.save(newEvent);

        superseded.setStatus(EventChainStatus.SUPERSEDED);
        cultivationEventService.save(superseded);

        autoCompleteTaskForEvent(newEvent, original.getRecordedBy(), principal, batch, now);

        if (batchTaskService != null) {
            batchTaskService.findByCompletionEventId(superseded.getId()).ifPresent(task -> {
                if (request.getAmendReason().reopensTask()) {
                    task.setStatus(TaskStatus.ASSIGNED);
                    task.setCompletedAt(null);
                    task.setCompletionEvent(null);
                } else {
                    task.setStatus(TaskStatus.COMPLETED);
                    task.setCompletionEvent(newEvent);
                }
                batchTaskService.save(task);
            });
        }

        if (original.getEventType() == EventType.POLLINATION) {
            recalculateExpectedHarvestDate(batch, occurredAt);
        }

        return BaseResponse.build(toResponse(newEvent));
    }

    @Override
    @Transactional
    public BaseResponse<EventResponse> convertEventToTask(Long id) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        requireEngineer(principal);
        CultivationEvent event = loadEvent(id);

        if (event.getReviewStatus() != EventReviewStatus.UNREVIEWED) {
            throw new ConflictException(ErrorCode.EVENT_ALREADY_REVIEWED,
                    List.of("Chỉ có thể chuyển sự kiện chưa duyệt thành công việc"));
        }
        User worker = event.getRecordedBy();
        if (worker == null) {
            throw new ConflictException(ErrorCode.WORKER_INVALID_ROLE,
                    List.of("Sự kiện chưa có người ghi nhận nên không thể chuyển thành công việc"));
        }
        if (batchTaskService.existsByCompletionEventId(event.getId())) {
            throw new ConflictException(ErrorCode.EVENT_ORDER_INVALID,
                    List.of("Sự kiện đã được liên kết với một công việc"));
        }
        Batch batch = event.getBatch();
        ensureNotLocked(batch);
        requireBatchOwnerIfPresent(principal, batch);
        if (!Boolean.TRUE.equals(batchService.isAssigned(batch.getId(), worker.getId()))) {
            throw new ConflictException(ErrorCode.WORKER_NOT_ASSIGNED);
        }

        long now = System.currentTimeMillis();
        String targetHash = CanonicalJsonUtil.hashJson(event.getEventData());
        CultivationEvent assignedEvent = createMetaEvent(batch, EventType.TASK_ASSIGNED, targetHash,
                principal.getId(), now, OutboxTarget.PRIVATE);

        BatchTask task = BatchTask.builder()
                .batch(batch)
                .taskType(event.getEventType())
                .worker(worker)
                .assignedBy(userService.findById(principal.getId()).orElse(null))
                .assignedAt(now)
                .completedAt(now)
                .status(TaskStatus.COMPLETED)
                .event(assignedEvent)
                .completionEvent(event)
                .description(event.getNotes())
                .build();
        batchTaskService.save(task);

        Object occurredAtRaw = parsePayload(event.getEventData()).get("occurredAt");
        long eventOccurredAt = occurredAtRaw instanceof Number n ? n.longValue() : now;
        advanceBatchStage(event.getEventType(), batch, eventOccurredAt);
        if (event.getEventType() == EventType.POLLINATION) {
            recalculateExpectedHarvestDate(batch, eventOccurredAt);
        }

        return BaseResponse.build(toResponse(event));
    }

    private CultivationEvent loadEvent(Long id) {
        return cultivationEventService.findById(id)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.EVENT_NOT_FOUND));
    }

    private void ensureNotLocked(Batch batch) {
        BatchStatus status = batch.getStatus() == null ? BatchStatus.DRAFT : batch.getStatus();
        if (status.isLocked()) {
            throw new ConflictException(ErrorCode.BATCH_LOCKED);
        }
    }

    private void approvalScope(CultivationEvent event, UserSecurityDetailsPrincipal principal, boolean allowAdminOverride) {
        User recorder = event.getRecordedBy();

        if (event.getPendingApprover() != null && event.getPendingApprover().getId().equals(principal.getId())) {
            return;
        }

        if (recorder != null && recorder.getId().equals(principal.getId())) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }

        boolean isEngineer = principal.hasRole(RoleEnum.ENGINEER.name());
        boolean isAdmin = principal.hasRole(RoleEnum.ADMIN.name());
        if (allowAdminOverride && isAdmin) {
            return;
        }
        if (isEngineer) {
            Batch batch = event.getBatch();
            if (batch != null && batch.resolveOwnerEngineer() != null && !batch.isOwnedByEngineer(principal.getId())) {
                throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
            }
            return;
        }

        throw new PermissionDeniedException(ErrorCode.EVENT_APPROVER_NOT_ASSIGNED);
    }

    private void requireEngineer(UserSecurityDetailsPrincipal principal) {
        if (!principal.hasRole(RoleEnum.ENGINEER.name())) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
    }

    private void requireAdmin(UserSecurityDetailsPrincipal principal) {
        if (!principal.hasRole(RoleEnum.ADMIN.name())) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
    }

    private CultivationEvent createMetaEvent(Batch batch, EventType type, String targetHash, Long actorId, long now, OutboxTarget target) {
        String prevHash = resolvePrevHash(batch.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("targetEventHash", targetHash);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("schemaVersion", 1);
        payload.put("eventType", type.name());
        payload.put("batchCode", batch.getBatchCode());
        payload.put("occurredAt", now);
        payload.put("actorRef", "U" + actorId);
        payload.put("prevHash", prevHash);
        payload.put("data", data);

        String json = CanonicalJsonUtil.toCanonicalJson(payload);
        String hash = CanonicalJsonUtil.hashJson(json);
        String batchIdHash = org.web3j.crypto.Hash.sha3String(batch.getBatchCode());
        int seq = outboxEventService.findNextSeqByBatchIdHash(batchIdHash);

        CultivationEvent meta = CultivationEvent.builder()
                .batch(batch)
                .seq(seq)
                .eventType(type)
                .status(EventChainStatus.CONFIRMED)
                .reviewStatus(EventReviewStatus.APPROVED)
                .recordedBy(userService.findById(actorId).orElse(null))
                .recordedAt(now)
                .eventData(json)
                .prevHash(prevHash)
                .build();
        cultivationEventService.save(meta);

        String outboxJson = buildOutboxPayload(batchIdHash, meta.getId(), hash, prevHash, payload);
        OutboxEvent outbox = OutboxEvent.builder()
                .batchIdHash(batchIdHash)
                .seq(seq)
                .targetChain(target)
                .payload(outboxJson)
                .status(OutboxEvent.OutboxStatus.PENDING)
                .retryCount(0)
                .build();
        outboxEventService.persist(outbox);
        return meta;
    }

    private void autoCompleteTaskForEvent(CultivationEvent event, User originalRecorder, UserSecurityDetailsPrincipal principal, Batch batch, long now) {
        User farmer = originalRecorder != null ? originalRecorder : event.getRecordedBy();
        if (farmer == null || farmer.getRoles() == null || farmer.getRoles().isEmpty()) {
            return;
        }
        boolean isStaff = farmer.getRoles().stream().anyMatch(r ->
                r.getRoleName() == RoleEnum.ENGINEER || r.getRoleName() == RoleEnum.ADMIN);
        if (isStaff) {
            return;
        }

        BatchTask task = batchTaskService.findByBatchAndStatus(batch.getId(), TaskStatus.ASSIGNED).stream()
                .filter(t -> t.getTaskType() == event.getEventType())
                .findFirst().orElse(null);
        if (task == null) {
            String targetHash = CanonicalJsonUtil.hashJson(event.getEventData());
            CultivationEvent assignedEvent = createMetaEvent(batch, EventType.TASK_ASSIGNED, targetHash,
                    principal.getId(), now, OutboxTarget.PRIVATE);
            task = BatchTask.builder()
                    .batch(batch)
                    .taskType(event.getEventType())
                    .worker(farmer)
                    .assignedBy(userService.findById(principal.getId()).orElse(null))
                    .assignedAt(now)
                    .event(assignedEvent)
                    .description(event.getNotes())
                    .build();
        }
        task.setStatus(TaskStatus.COMPLETED);
        task.setCompletedAt(now);
        task.setCompletionEvent(event);
        batchTaskService.save(task);
    }

    private String buildOutboxPayload(String batchIdHash, Long eventId, String eventHash, String prevHash,
                                      Map<String, Object> payload) {
        Map<String, Object> outboxMap = new LinkedHashMap<>();
        outboxMap.put("batchId", batchIdHash);
        if (eventId != null) {
            outboxMap.put("eventId", eventId);
        }
        outboxMap.put("eventHash", eventHash);
        outboxMap.put("prevHash", prevHash);
        outboxMap.put("payload", CanonicalJsonUtil.sortMap(payload));
        return CanonicalJsonUtil.toCanonicalJson(outboxMap);
    }

    private String resolvePrevHash(Long batchId) {
        if (batchId == null) {
            return GENESIS_PREV_HASH;
        }
        return cultivationEventService.findTopByBatchIdOrderBySeqDesc(batchId)
                .map(CultivationEvent::getEventData)
                .map(CanonicalJsonUtil::hashJson)
                .orElse(GENESIS_PREV_HASH);
    }

    private long parseOccurredAt(String raw, long defaultNow) {
        if (raw == null || raw.isBlank()) {
            return defaultNow;
        }
        try {
            return OffsetDateTime.parse(raw).toInstant().toEpochMilli();
        } catch (DateTimeParseException e) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_SCHEMA_INVALID, List.of("occurredAt không hợp lệ"));
        }
    }

    private BatchAssignment findRecorderAssignment(CultivationEvent event) {
        if (event.getBatch() == null || event.getRecordedBy() == null) {
            return null;
        }
        return batchService.findAssignments(event.getBatch().getId()).stream()
                .filter(a -> a.getAssignee() != null && a.getAssignee().getId().equals(event.getRecordedBy().getId()))
                .findFirst().orElse(null);
    }

    @SuppressWarnings("unchecked")
    private EventResponse toResponse(CultivationEvent event) {
        Map<String, Object> payload = parsePayload(event.getEventData());
        Map<String, Object> data = payload.get("data") instanceof Map
                ? new LinkedHashMap<>((Map<String, Object>) payload.get("data"))
                : new LinkedHashMap<>();
        data.remove("targetEventHash");
        if (data.get("varietyId") instanceof Number n) {
            data.remove("varietyId");
            Variety variety = varietyService.findById(n.longValue());
            if (variety != null) {
                data.put("varietyName", variety.getName());
            }
        }
        if (event.getEventType() == EventType.POLLINATION && data.get("method") instanceof String method) {
            data.put("method", PollinationMethodLabel.translate(method));
        }
        if (event.getEventType() == EventType.GROWTH_MILESTONE && data.get("stage") instanceof String stage) {
            data.put("stage", GrowthStageLabel.translate(stage));
        }
        if (event.getEventType() == EventType.TASK_ASSIGNED) {
            if (data.get("taskType") instanceof String taskType) {
                data.put("taskType", TaskTypeLabel.translate(taskType));
            }
            if (data.get("workerId") instanceof Number n) {
                data.remove("workerId");
                userService.findById(n.longValue())
                        .map(User::getFullName)
                        .ifPresent(name -> data.put("workerName", name));
            }
            if (data.get("taskId") instanceof Number n) {
                data.remove("taskId");
                batchTaskService.findById(n.longValue())
                        .map(BatchTask::getTaskType)
                        .map(type -> type == null ? null : TaskTypeLabel.translate(type.name()))
                        .ifPresent(name -> data.put("taskName", name));
            }
        }
        if (data.get("assignedAt") instanceof Number n) {
            data.put("assignedAt", toIso(n.longValue()));
        }
        if (data.get("dueDate") instanceof Number n) {
            data.put("dueDate", toIso(n.longValue()));
        }
        Long occurredAt = payload.get("occurredAt") instanceof Number n ? n.longValue() : event.getRecordedAt();
        BatchAssignment assignment = findRecorderAssignment(event);
        User assigner = assignment == null ? null : assignment.getAssigner();
        return EventResponse.builder()
                .id(event.getId())
                .batchId(event.getBatch() == null ? null : event.getBatch().getId())
                .seq(event.getSeq())
                .eventType(event.getEventType() == null ? null : event.getEventType().name())
                .status(event.getStatus() == null ? null : event.getStatus().name())
                .reviewStatus(event.getReviewStatus() == null ? null : event.getReviewStatus().name())
                .data(data)
                .notes(event.getNotes())
                .eventHash(CanonicalJsonUtil.hashJson(event.getEventData()))
                .prevHash(event.getPrevHash())
                .merkleProof(event.getMerkleProof())
                .recordedById(event.getRecordedBy() == null ? null : event.getRecordedBy().getId())
                .recordedByName(event.getRecordedBy() == null ? null : event.getRecordedBy().getFullName())
                .occurredAt(toIso(occurredAt))
                .recordedAt(toIso(event.getRecordedAt()))
                .reviewedById(event.getReviewedBy() == null ? null : event.getReviewedBy().getId())
                .reviewedAt(toIso(event.getReviewedAt()))
                .amendsEventId(event.getAmendsEvent() == null ? null : event.getAmendsEvent().getId())
                .amendReason(event.getAmendReason() == null ? null : event.getAmendReason().name())
                .batchCode(event.getBatch() == null ? null : event.getBatch().getBatchCode())
                .greenhouseId(event.getBatch() == null || event.getBatch().getGreenhouse() == null ? null : event.getBatch().getGreenhouse().getId())
                .greenhouseName(event.getBatch() == null || event.getBatch().getGreenhouse() == null ? null : event.getBatch().getGreenhouse().getName())
                .pendingApproverId(event.getPendingApprover() == null ? null : event.getPendingApprover().getId())
                .assignerId(assigner == null ? null : assigner.getId())
                .assignerActive(assigner == null ? null : assigner.isActive())
                .taskId(batchTaskService.findByCompletionEventId(event.getId())
                        .map(BatchTask::getId).orElse(null))
                .build();
    }

    private static String toIso(Long epochMillis) {
        return epochMillis == null ? null : Instant.ofEpochMilli(epochMillis).toString();
    }

    private Map<String, Object> parsePayload(String payload) {
        if (payload == null || payload.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return MAPPER.readValue(payload, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    @Override
    public void validateStageForCreation(EventType type, Batch batch) {
        BatchStatus status = batch.getStatus() == null ? BatchStatus.DRAFT : batch.getStatus();
        switch (type) {
            case SOWING -> {
                if (status != BatchStatus.DRAFT) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Sự kiện xuống giống chỉ ghi nhận khi lô ở trạng thái DRAFT"));
                }
            }
            case GROWTH_MILESTONE -> {
                if (status != BatchStatus.SEEDED && status != BatchStatus.TWO_LEAVES) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Ghi nhận ra lá chỉ khi lô đang ở giai đoạn SEEDED hoặc TWO_LEAVES"));
                }
            }
            case VINE_TRAINING -> {
                if (status != BatchStatus.SIX_LEAVES) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Quấn dây chỉ ghi nhận khi lô đạt 6 lá thật (SIX_LEAVES)"));
                }
            }
            case TOPPING_PRUNING -> {
                if (status != BatchStatus.VINE_TRAINING) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Bấm ngọn chỉ ghi nhận khi lô đang quấn dây (VINE_TRAINING)"));
                }
            }
            case FLOWER_SELECTION -> {
                if (status != BatchStatus.TOPPING) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Tuyển bông chỉ ghi nhận sau khi bấm ngọn (TOPPING)"));
                }
            }
            case POLLINATION -> {
                if (status != BatchStatus.FLOWER_SELECTION && status != BatchStatus.POLLINATED) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Thụ phấn chỉ ghi nhận ở giai đoạn chọn hoa (FLOWER_SELECTION) hoặc đang thụ phấn (POLLINATED)"));
                }
            }
            case FRUIT_SELECTION -> {
                if (status != BatchStatus.POLLINATED) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Tuyển trái chỉ ghi nhận sau khi thụ phấn (POLLINATED)"));
                }
            }
            case NETTING -> {
                if (status != BatchStatus.FRUIT_GROWING) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Lên lưới chỉ ghi nhận khi lô đang nuôi trái (FRUIT_GROWING)"));
                }
            }
            case SWEETENING_START -> {
                if (status != BatchStatus.NETTING) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Bắt đầu tạo ngọt chỉ ghi nhận sau khi lên lưới (NETTING)"));
                }
            }
            case POLLINATION_ISOLATION -> {
                if (status != BatchStatus.SWEETENING && status != BatchStatus.QUARANTINE) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Ngừng phân cách ly chỉ ghi nhận ở giai đoạn tạo ngọt (SWEETENING) hoặc cách ly (QUARANTINE)"));
                }
            }
            case BRIX_MEASUREMENT -> {
                if (!LATE_CULTIVATION_STAGES.contains(status)) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Đo độ Brix chỉ ghi nhận từ giai đoạn tạo ngọt (SWEETENING) đến lấy mẫu kiểm tra (SAMPLE_TESTING)"));
                }
            }
            case FERTILIZE_IRRIGATE -> {
                if (!FERTILIZABLE_STAGES.contains(status)) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Không thể bón phân khi lô chưa xuống giống hoặc đang trong giai đoạn cách ly/kiểm định"));
                }
            }
            case SPRAY_PESTICIDE -> {
                if (!FERTILIZABLE_STAGES.contains(status)) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Không thể phun thuốc khi lô chưa xuống giống hoặc đang trong giai đoạn cách ly/kiểm định"));
                }
            }
            case IRRIGATE, PRUNE_SHOOTS -> {
                if (!ACTIVE_CULTIVATION_STAGES.contains(status)) {
                    throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                            List.of("Chỉ ghi nhận tưới nước / tỉa chồi khi lô đang trong giai đoạn canh tác"));
                }
            }
            case HARVEST -> throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                    List.of("Vui lòng sử dụng chức năng Thu hoạch sau khi lô đạt kiểm định QC"));
            case NOTE -> {
                // Allowed in any non-locked batch status
            }
            default -> {
                // System meta events handled via dedicated flows
            }
        }
    }

    @Override
    public void advanceBatchStage(EventType type, Batch batch, long occurredAt) {
        if (NON_AMENDABLE_TYPES.contains(type)) {
            return;
        }
        BatchStatus status = batch.getStatus() == null ? BatchStatus.DRAFT : batch.getStatus();
        boolean changed = false;

        if (type == EventType.SOWING && status == BatchStatus.DRAFT && batch.canFire(BatchEvent.SEED)) {
            batch.fire(BatchEvent.SEED);
            changed = true;
        } else if (type == EventType.GROWTH_MILESTONE) {
            BatchEvent milestone = status == BatchStatus.SEEDED ? BatchEvent.REACH_TWO_LEAVES
                    : status == BatchStatus.TWO_LEAVES ? BatchEvent.REACH_SIX_LEAVES : null;
            if (milestone != null && batch.canFire(milestone)) {
                batch.fire(milestone);
                changed = true;
            }
        } else if (type == EventType.VINE_TRAINING && batch.canFire(BatchEvent.TRAIN_VINE)) {
            batch.fire(BatchEvent.TRAIN_VINE);
            changed = true;
        } else if (type == EventType.TOPPING_PRUNING && batch.canFire(BatchEvent.TOP_VINE)) {
            batch.fire(BatchEvent.TOP_VINE);
            changed = true;
        } else if (type == EventType.FLOWER_SELECTION && batch.canFire(BatchEvent.SELECT_FLOWER)) {
            batch.fire(BatchEvent.SELECT_FLOWER);
            changed = true;
        } else if (type == EventType.FRUIT_SELECTION && batch.canFire(BatchEvent.SELECT_FRUIT)) {
            batch.fire(BatchEvent.SELECT_FRUIT);
            changed = true;
            if (batch.canFire(BatchEvent.GROW_FRUIT)) {
                batch.fire(BatchEvent.GROW_FRUIT);
                changed = true;
            }
        } else if (type == EventType.NETTING && batch.canFire(BatchEvent.START_NETTING)) {
            batch.fire(BatchEvent.START_NETTING);
            changed = true;
        } else if (type == EventType.SWEETENING_START && batch.canFire(BatchEvent.START_SWEETENING)) {
            batch.fire(BatchEvent.START_SWEETENING);
            changed = true;
        } else if (type == EventType.POLLINATION) {
            if (status == BatchStatus.FLOWER_SELECTION && batch.canFire(BatchEvent.POLLINATE)) {
                batch.fire(BatchEvent.POLLINATE);
                changed = true;
            }
        } else if (type == EventType.POLLINATION_ISOLATION
                && status == BatchStatus.SWEETENING
                && batch.canFire(BatchEvent.START_QUARANTINE)) {
            batch.fire(BatchEvent.START_QUARANTINE);
            changed = true;
        }

        if (changed) {
            batchService.save(batch);
            markObsoleteTasks(batch);
        }
    }

    private void markObsoleteTasks(Batch batch) {
        List<BatchTask> assignedTasks = batchTaskService.findByBatchAndStatus(batch.getId(), TaskStatus.ASSIGNED);
        for (BatchTask task : assignedTasks) {
            BatchStatus taskStage = getStageForEventType(task.getTaskType());
            if (taskStage != null && isBeforeStage(taskStage, batch.getStatus())) {
                task.setStatus(TaskStatus.UNCOMPLETED);
                batchTaskService.save(task);
            }
        }
    }

    private BatchStatus getStageForEventType(EventType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case SOWING -> BatchStatus.SEEDED;
            case GROWTH_MILESTONE -> BatchStatus.TWO_LEAVES;
            case VINE_TRAINING -> BatchStatus.VINE_TRAINING;
            case TOPPING_PRUNING -> BatchStatus.TOPPING;
            case FLOWER_SELECTION -> BatchStatus.FLOWER_SELECTION;
            case POLLINATION -> BatchStatus.POLLINATED;
            case FRUIT_SELECTION -> BatchStatus.FRUIT_SELECTION;
            case NETTING -> BatchStatus.NETTING;
            case SWEETENING_START -> BatchStatus.SWEETENING;
            case POLLINATION_ISOLATION -> BatchStatus.QUARANTINE;
            case BRIX_MEASUREMENT -> BatchStatus.SAMPLE_TESTING;
            default -> null;
        };
    }

    private boolean isBeforeStage(BatchStatus a, BatchStatus b) {
        return a.ordinal() < b.ordinal();
    }

    private boolean recalculateExpectedHarvestDate(Batch batch, long occurredAt) {
        Variety variety = batch.getVariety();
        if (variety == null) {
            return false;
        }
        Integer days = variety.getGrowthCycleDays();
        if (days == null || days <= 0) {
            return false;
        }
        long expectedHarvestMillis = Instant.ofEpochMilli(occurredAt)
                .plus(Duration.ofDays(days))
                .toEpochMilli();
        batch.setExpectedHarvestDate(expectedHarvestMillis);
        batchService.save(batch);
        return true;
    }

    private void validateOrdering(EventType type, Map<String, Object> data, Batch batch, long occurredAt) {
        if (type == EventType.GROWTH_MILESTONE && data != null) {
            BatchStatus status = batch.getStatus() == null ? BatchStatus.DRAFT : batch.getStatus();
            String expected = status == BatchStatus.SEEDED ? "TWO_LEAVES"
                    : status == BatchStatus.TWO_LEAVES ? "SIX_LEAVES" : null;
            if (expected != null && !expected.equals(data.get("stage"))) {
                throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                        List.of("Giai đoạn ra lá phải là " + expected + " ở trạng thái hiện tại"));
            }
        }
        if (type == EventType.POLLINATION && batch.getStartDate() != null) {
            if (occurredAt < batch.getStartDate()) {
                throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID, List.of("Thụ phấn phải sau khi xuống giống"));
            }
        }
        if (type == EventType.POLLINATION_ISOLATION && data != null) {
            int requiredDays = batch.getVariety() != null && batch.getVariety().getMinIsolationDays() != null
                    ? batch.getVariety().getMinIsolationDays()
                    : DEFAULT_MIN_ISOLATION_DAYS;
            Object raw = data.get("isolationDays");
            if (raw instanceof Number number && number.intValue() < requiredDays) {
                throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                        List.of("Số ngày cách li nhỏ hơn tối thiểu " + requiredDays));
            }
        }
    }

    private UserSecurityDetailsPrincipal requirePrincipal() {
        UserSecurityDetailsPrincipal principal = currentUser.get();
        if (principal == null || principal.getId() == null) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        return principal;
    }

    private void requireBatchAccess(UserSecurityDetailsPrincipal principal, Batch batch) {
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        if (principal.hasRole(RoleEnum.ADMIN.name())
                || principal.hasRole(RoleEnum.PACKER.name())
                || principal.hasRole(RoleEnum.QUALITY_CONTROL.name())) {
            return;
        }
        if (principal.hasRole(RoleEnum.ENGINEER.name())) {
            if (!batch.isOwnedByEngineer(principal.getId())) {
                throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
            }
            return;
        }
        if (principal.hasRole(RoleEnum.FARMER.name())
                && !Boolean.TRUE.equals(batchService.isAssigned(batch.getId(), principal.getId()))) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }
    }

    private void requireBatchOwnerIfPresent(UserSecurityDetailsPrincipal principal, Batch batch) {
        if (principal.hasRole(RoleEnum.ADMIN.name())) {
            return;
        }
        if (batch != null && batch.resolveOwnerEngineer() != null && !batch.isOwnedByEngineer(principal.getId())) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }
    }
}
