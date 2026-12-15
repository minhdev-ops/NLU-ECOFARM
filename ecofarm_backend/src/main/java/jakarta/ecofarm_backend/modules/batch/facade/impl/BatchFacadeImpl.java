package jakarta.ecofarm_backend.modules.batch.facade.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.dto.request.AuditLogParam;
import jakarta.ecofarm_backend.common.dto.request.PageCriteria;
import jakarta.ecofarm_backend.common.dto.response.AuditLogResponse;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.common.dto.response.WorkerSummaryResponse;
import jakarta.ecofarm_backend.common.enums.BatchEvent;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.ReviewAction;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.*;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.*;
import jakarta.ecofarm_backend.modules.batch.dto.*;
import jakarta.ecofarm_backend.modules.batch.facade.BatchFacade;
import jakarta.ecofarm_backend.modules.event.facade.BatchTaskFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.transaction.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

@ApplicationScoped
public class BatchFacadeImpl implements BatchFacade {

    private static final DateTimeFormatter BATCH_CODE_DATE = DateTimeFormatter.ofPattern("ddMMyy");
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final EnumSet<BatchEvent> MANUAL_STAGE_EVENTS = EnumSet.of(
            BatchEvent.SEED,
            BatchEvent.REACH_TWO_LEAVES,
            BatchEvent.REACH_SIX_LEAVES,
            BatchEvent.TRAIN_VINE,
            BatchEvent.TOP_VINE,
            BatchEvent.SELECT_FLOWER,
            BatchEvent.POLLINATE,
            BatchEvent.SELECT_FRUIT,
            BatchEvent.GROW_FRUIT,
            BatchEvent.START_NETTING,
            BatchEvent.START_SWEETENING,
            BatchEvent.START_QUARANTINE,
            BatchEvent.START_SAMPLE_TESTING,
            BatchEvent.REJECT
    );

    @Inject
    private BatchService batchService;

    @Inject
    private GreenhouseService greenhouseService;

    @Inject
    private VarietyService varietyService;

    @Inject
    private UserService userService;

    @Inject
    private AuditLogService auditLogService;

    @Inject
    private CurrentUserUtil currentUser;

    @Inject
    private HttpServletRequest httpRequest;

    @Inject
    private QcService qcService;

    @Inject
    private BatchTaskFacade batchTaskFacade;

    @Override
    public BaseResponse<Long> countBatches(PageCriteria criteria) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        applyVisibilityScope(criteria, principal);
        return BaseResponse.build(batchService.countBatches(criteria));
    }

    @Override
    public BaseResponse<CursorPageResponse<BatchListItemResponse>> findBatchesByCriteria(PageCriteria criteria) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        applyVisibilityScope(criteria, principal);

        List<Batch> batches = batchService.findPage(criteria);
        boolean hasMore = batches.size() > PageCriteria.LENGTH;
        List<Batch> page = hasMore ? batches.subList(0, PageCriteria.LENGTH) : batches;

        List<Long> ids = page.stream().map(Batch::getId).toList();
        Map<Long, Long> workerCounts = batchService.countAssignmentsByBatchIds(ids);
        Map<Long, Long> pollinationDates = batchService.findPollinationDates(ids);

        List<BatchListItemResponse> content = page.stream()
                .map(b -> toListItem(b, workerCounts.getOrDefault(b.getId(), 0L), pollinationDates.get(b.getId())))
                .toList();

        Long lastIndex = page.isEmpty() ? null : page.get(page.size() - 1).getId();
        return BaseResponse.build(new CursorPageResponse<>(content, lastIndex, hasMore));
    }

    @Override
    public BaseResponse<BatchDetailResponse> findBatchDetail(Long batchId) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }

        ensureCanViewBatch(principal, batch);

        return BaseResponse.build(toDetail(batch));
    }

    @Override
    @Transactional
    public BaseResponse<BatchDetailResponse> createBatch(CreateBatchRequest request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        User actor = requireEngineer(actorId);

        Greenhouse greenhouse = greenhouseService.findById(request.getGreenhouseId());
        if (greenhouse == null) {
            throw new EntityNotFoundException(ErrorCode.GREENHOUSE_NOT_FOUND);
        }

        Variety variety = varietyService.findById(request.getVarietyId());
        if (variety == null) {
            throw new EntityNotFoundException(ErrorCode.VARIETY_NOT_FOUND);
        }

        LocalDate startLocalDate = Instant.ofEpochMilli(request.getStartDate())
                .atZone(ZoneId.systemDefault())
                .toLocalDate();
        Long expectedHarvest = startLocalDate.plusDays(variety.getGrowthCycleDays())
                    .atStartOfDay(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli();


        Batch batch = Batch.builder()
                .batchCode(uniqueBatchCode(greenhouse, startLocalDate))
                .greenhouse(greenhouse)
                .variety(variety)
                .status(BatchStatus.DRAFT)
                .startDate(request.getStartDate())
                .expectedHarvestDate(expectedHarvest)
                .quantityPlanted(request.getQuantityPlanted())
                .notes(request.getNotes())
                .createdBy(actor)
                .assignedEngineer(actor)
                .build();
        batchService.save(batch);

        auditLogService.persist(buildAuditLog(AuditLogParam.builder()
                .actorId(actorId)
                .action("BATCH_CREATE")
                .entityType("batches")
                .entityId(batch.getId())
                .changes(toJson(Map.of("batchCode", batch.getBatchCode(), "status", batch.getStatus())))
                .ipAddress(ipAddr)
                .userAgent(resolveUserAgent())
                .timestamp(System.currentTimeMillis())
                .build()));

        return BaseResponse.build(toDetail(batch));
    }

    @Override
    @Transactional
    public BaseResponse<BatchDetailResponse> updateBatch(Long batchId, UpdateBatchRequest request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        requireEngineer(actorId);

        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        ensureBatchOwnerEngineer(batch, actorId);
        if (statusOf(batch).isLocked()) {
            throw new ConflictException(ErrorCode.BATCH_LOCKED);
        }
        if (request.getVersion() != null && !request.getVersion().equals(batch.getVersion())) {
            throw new ConflictException(ErrorCode.VERSION_CONFLICT);
        }

        if (request.getStartDate() != null) {
            batch.setStartDate(request.getStartDate());
        }
        if (request.getExpectedHarvestDate() != null) {
            batch.setExpectedHarvestDate(request.getExpectedHarvestDate());
        }
        if (request.getActualHarvestDate() != null) {
            batch.setActualHarvestDate(request.getActualHarvestDate());
        }
        if (request.getQuantityPlanted() != null) {
            batch.setQuantityPlanted(request.getQuantityPlanted());
        }
        if (request.getNotes() != null) {
            batch.setNotes(request.getNotes());
        }
        Batch updated = batchService.save(batch);

        Map<String, Object> changeMap = new LinkedHashMap<>();
        changeMap.put("startDate", updated.getStartDate());
        changeMap.put("expectedHarvestDate", updated.getExpectedHarvestDate());
        changeMap.put("quantityPlanted", updated.getQuantityPlanted());
        auditLogService.persist(buildAuditLog(AuditLogParam.builder()
                .actorId(actorId)
                .action("BATCH_UPDATE")
                .entityType("batches")
                .entityId(batchId)
                .changes(toJson(changeMap))
                .ipAddress(ipAddr)
                .userAgent(resolveUserAgent())
                .timestamp(System.currentTimeMillis())
                .build()));

        return BaseResponse.build(toDetail(updated));
    }

    @Override
    @Transactional
    public BaseResponse<BatchDetailResponse> reassignEngineer(Long batchId, ReassignBatchEngineerRequest request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        requireAdmin(actorId);

        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        if (request.getVersion() != null && !request.getVersion().equals(batch.getVersion())) {
            throw new ConflictException(ErrorCode.VERSION_CONFLICT);
        }

        User newEngineer = userService.findById(request.getEngineerId())
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));
        if (!newEngineer.isActive() || !hasRole(newEngineer, RoleEnum.ENGINEER)) {
            throw new ConflictException(ErrorCode.WORKER_INVALID_ROLE,
                    List.of("Người dùng được gán phải có vai trò ENGINEER và đang hoạt động"));
        }

        User previousEngineer = batch.resolveOwnerEngineer();
        // Giữ nguyên batch.createdBy và toàn bộ lịch sử công việc/sự kiện/QC của kỹ sư cũ,
        // chỉ chuyển quyền phụ trách hiện tại sang kỹ sư mới.
        batch.setAssignedEngineer(newEngineer);
        Batch saved = batchService.save(batch);

        Map<String, Object> changeMap = new LinkedHashMap<>();
        changeMap.put("previousEngineerId", previousEngineer == null ? null : previousEngineer.getId());
        changeMap.put("previousEngineerName", previousEngineer == null ? null : previousEngineer.getFullName());
        changeMap.put("previousEngineerEmail", previousEngineer == null ? null : previousEngineer.getEmail());
        changeMap.put("previousEngineerActive", previousEngineer == null ? null : previousEngineer.isActive());
        changeMap.put("newEngineerId", newEngineer.getId());
        changeMap.put("newEngineerName", newEngineer.getFullName());
        changeMap.put("newEngineerEmail", newEngineer.getEmail());
        if (request.getReason() != null && !request.getReason().isBlank()) {
            changeMap.put("reason", request.getReason().trim());
        }
        auditLogService.persist(buildAuditLog(AuditLogParam.builder()
                .actorId(actorId)
                .action("BATCH_REASSIGN_ENGINEER")
                .entityType("batches")
                .entityId(batchId)
                .changes(toJson(changeMap))
                .ipAddress(ipAddr)
                .userAgent(resolveUserAgent())
                .timestamp(System.currentTimeMillis())
                .build()));

        return BaseResponse.build(toDetail(saved));
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> deleteBatch(Long batchId) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        requireEngineer(actorId);

        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        ensureBatchOwnerEngineer(batch, actorId);
        if (statusOf(batch) != BatchStatus.DRAFT) {
            throw new ConflictException(ErrorCode.BATCH_LOCKED);
        }
        if (batchService.countEvents(batchId) > 0 || !batchService.findAssignments(batchId).isEmpty()) {
            throw new ConflictException(ErrorCode.CATALOG_DELETE_LOCKED);
        }

        batch.setActive(false);
        batchService.save(batch);

        auditLogService.persist(buildAuditLog(AuditLogParam.builder()
                .actorId(actorId)
                .action("BATCH_DELETE")
                .entityType("batches")
                .entityId(batchId)
                .changes(toJson(Map.of("batchCode", batch.getBatchCode())))
                .ipAddress(ipAddr)
                .userAgent(resolveUserAgent())
                .timestamp(System.currentTimeMillis())
                .build()));

        return BaseResponse.build(Boolean.TRUE);
    }

    @Override
    @Transactional
    public BaseResponse<BatchDetailResponse> transitionStatus(Long batchId, TransitionBatchStatusRequest request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        requireEngineer(actorId);

        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        ensureBatchOwnerEngineer(batch, actorId);

        BatchStatus fromStatus = statusOf(batch);
        if (fromStatus.isLocked()) {
            throw new ConflictException(ErrorCode.BATCH_LOCKED);
        }

        BatchEvent event = request.getEvent();
        if (!MANUAL_STAGE_EVENTS.contains(event)) {
            throw new ConflictException(ErrorCode.EVENT_ORDER_INVALID,
                    List.of("Sự kiện " + event + " phải thực hiện qua quy trình chuyên biệt"));
        }
        if (!batch.canFire(event)) {
            throw new ConflictException(ErrorCode.EVENT_ORDER_INVALID,
                    List.of("Không thể chuyển từ trạng thái " + fromStatus + " bằng " + event));
        }

        BatchStatus toStatus = batch.fire(event);
        Batch saved = batchService.save(batch);

        Map<String, Object> changeMap = new LinkedHashMap<>();
        changeMap.put("fromStatus", fromStatus.name());
        changeMap.put("toStatus", toStatus.name());
        changeMap.put("event", event.name());
        if (request.getNotes() != null && !request.getNotes().isBlank()) {
            changeMap.put("notes", request.getNotes().trim());
        }
        auditLogService.persist(buildAuditLog(AuditLogParam.builder()
                .actorId(actorId)
                .action("BATCH_STATUS_TRANSITION")
                .entityType("batches")
                .entityId(batchId)
                .changes(toJson(changeMap))
                .ipAddress(ipAddr)
                .userAgent(resolveUserAgent())
                .timestamp(System.currentTimeMillis())
                .build()));

        return BaseResponse.build(toDetail(saved));
    }

    @Override
    public BaseResponse<CursorPageResponse<WorkerSummaryResponse>> findBatchWorkers(Long lastIndex, String role) {
        Long cursor = lastIndex == null || lastIndex <= 0 ? null : lastIndex;
        List<User> users = userService.findActiveWorkerPage(role, cursor, PageCriteria.LENGTH + 1);
        boolean hasMore = users.size() > PageCriteria.LENGTH;
        List<User> page = hasMore ? users.subList(0, PageCriteria.LENGTH) : users;
        Long nextIndex = page.isEmpty() ? null : page.get(page.size() - 1).getId();
        List<WorkerSummaryResponse> content = page.stream().map(this::toWorker).toList();
        return BaseResponse.build(new CursorPageResponse<>(content, nextIndex, hasMore));
    }

    @Override
    public BaseResponse<CursorPageResponse<WorkerSummaryResponse>> findAssignedWorkersByBatchId(Long batchId, Long lastIndex) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        ensureCanViewBatch(principal, batch);
        Long cursor = lastIndex == null || lastIndex <= 0 ? null : lastIndex;
        List<User> users = batchService.findAssignedWorkerPage(batchId, cursor, PageCriteria.LENGTH + 1);
        boolean hasMore = users.size() > PageCriteria.LENGTH;
        List<User> page = hasMore ? users.subList(0, PageCriteria.LENGTH) : users;
        Long nextIndex = page.isEmpty() ? null : page.get(page.size() - 1).getId();
        List<WorkerSummaryResponse> content = page.stream().map(this::toWorker).toList();
        return BaseResponse.build(new CursorPageResponse<>(content, nextIndex, hasMore));
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> addWorkers(Long batchId, AssignWorkersRequest request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        requireEngineer(actorId);

        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        ensureBatchOwnerEngineer(batch, actorId);
        if (statusOf(batch).isLocked()) {
            throw new ConflictException(ErrorCode.BATCH_LOCKED);
        }

        List<Long> userIds = request.getUserIds() == null ? List.of() : request.getUserIds().stream().distinct().toList();
        Set<Long> existing = new HashSet<>(batchService.findAssignedUserIds(batchId));
        List<String> errors = new ArrayList<>();
        List<User> toAdd = new ArrayList<>();
        for (Long userId : userIds) {
            if (existing.contains(userId)) {
                continue;
            }
            User worker = userService.findById(userId).orElse(null);
            boolean isValidRole = worker != null && (hasRole(worker, RoleEnum.FARMER) || hasRole(worker, RoleEnum.QUALITY_CONTROL));
            if (worker == null || !worker.isActive() || !isValidRole) {
                errors.add("Người lao động " + userId + " không hợp lệ");
                continue;
            }
            toAdd.add(worker);
        }
        if (!errors.isEmpty()) {
            throw new ConflictException(ErrorCode.INVALID_WORKER, errors);
        }

        long now = System.currentTimeMillis();
        User assigner = requireActor(actorId);
        List<Long> added = new ArrayList<>();
        for (User worker : toAdd) {
            batchService.persistAssignment(BatchAssignment.builder()
                    .batch(batch)
                    .assignee(worker)
                    .assigner(assigner)
                    .assignedAt(now)
                    .build());
            added.add(worker.getId());
        }

        auditLogService.persist(buildAuditLog(AuditLogParam.builder()
                .actorId(actorId)
                .action("BATCH_ADD_WORKERS")
                .entityType("batches")
                .entityId(batchId)
                .changes(toJson(Map.of("userIds", added)))
                .ipAddress(ipAddr)
                .userAgent(resolveUserAgent())
                .timestamp(now)
                .build()));

        return BaseResponse.build(Boolean.TRUE);
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> removeWorkers(Long batchId, AssignWorkersRequest request) {
        Long actorId = resolveActorId();
        String ipAddr = resolveClientIp();
        requireEngineer(actorId);

        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        ensureBatchOwnerEngineer(batch, actorId);
        if (statusOf(batch).isLocked()) {
            throw new ConflictException(ErrorCode.BATCH_LOCKED);
        }

        List<Long> userIds = request.getUserIds() == null ? List.of() : request.getUserIds().stream().distinct().toList();
        batchService.removeAssignments(batchId, userIds);

        auditLogService.persist(buildAuditLog(AuditLogParam.builder()
                .actorId(actorId)
                .action("BATCH_REMOVE_WORKERS")
                .entityType("batches")
                .entityId(batchId)
                .changes(toJson(Map.of("userIds", userIds)))
                .ipAddress(ipAddr)
                .userAgent(resolveUserAgent())
                .timestamp(System.currentTimeMillis())
                .build()));

        return BaseResponse.build(Boolean.TRUE);
    }

    @Override
    @Transactional
    public BaseResponse<QcResponse> recordQc(Long batchId, RecordQcRequest request) {
        Long actorId = resolveActorId();
        String clientIp = resolveClientIp();
        QcRecordCommand command = new QcRecordCommand(
                batchId,
                request.getBrixSamples(),
                request.getWeightSamples(),
                request.getPassed(),
                request.getPhotoHashes(),
                request.getHarvestDate(),
                request.getNotes(),
                request.getOccurredAt(),
                actorId,
                clientIp
        );
        QcResult result = qcService.recordQc(command);
        return BaseResponse.build(toQcResponse(result.record(), result.message(), result.eventId()));
    }

    @Override
    @Transactional
    public BaseResponse<QcResponse> reviewQc(Long batchId, ReviewQcRequest request) {
        Long actorId = resolveActorId();
        String clientIp = resolveClientIp();
        ReviewAction action = ReviewAction.APPROVE.code().equalsIgnoreCase(request.getDecision())
                ? ReviewAction.APPROVE
                : ReviewAction.REJECT;
        QcReviewCommand command = new QcReviewCommand(
                batchId,
                action,
                request.getNotes(),
                actorId,
                clientIp
        );
        QcResult result = qcService.reviewQc(command);
        return BaseResponse.build(toQcResponse(result.record(), result.message()));
    }

    @Override
    public BaseResponse<QcResponse> getLatestQc(Long batchId) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        ensureCanViewBatch(principal, batch);
        QcRecord record = qcService.getLatestQc(batchId);
        if (record == null) {
            return BaseResponse.build((QcResponse) null);
        }
        return BaseResponse.build(toQcResponse(record, "Lấy bản ghi QC mới nhất thành công"));
    }

    @Override
    @Transactional
    public BaseResponse<HarvestResponse> harvestBatch(Long batchId, HarvestRequest request) {
        Long actorId = resolveActorId();
        String clientIp = resolveClientIp();
        HarvestCommand command = new HarvestCommand(
                batchId,
                request.getHarvestedAt(),
                request.getEstimatedQuantity(),
                request.getArea(),
                request.getNotes(),
                actorId,
                clientIp
        );
        HarvestResult result = qcService.harvestBatch(command);
        batchTaskFacade.autoCompleteTasksForBatch(batchId, EventType.HARVEST);
        return BaseResponse.build(toHarvestResponse(result));
    }

    private BatchDetailResponse toDetail(Batch batch) {
        Greenhouse greenhouse = batch.getGreenhouse();
        Variety variety = batch.getVariety();
        BatchStatus status = statusOf(batch);
        Long pollinationDate = batchService.findPollinationDate(batch.getId());

        List<String> allowedNextEvents = MANUAL_STAGE_EVENTS.stream()
                .filter(batch::canFire)
                .map(Enum::name)
                .toList();

        User ownerEngineer = batch.resolveOwnerEngineer();
        User creator = batch.getCreatedBy();

        return BatchDetailResponse.builder()
                .id(batch.getId())
                .batchCode(batch.getBatchCode())
                .status(status.name())
                .locked(status.isLocked())
                .greenhouseId(greenhouse == null ? null : greenhouse.getId())
                .greenhouseName(greenhouse == null ? null : greenhouse.getName())
                .varietyId(variety == null ? null : variety.getId())
                .varietyName(variety == null ? null : variety.getName())
                .growthCycleDays(variety == null ? null : variety.getGrowthCycleDays())
                .minBrix(variety == null ? null : variety.getMinBrix())
                .maxBrix(variety == null ? null : variety.getMaxBrix())
                .minWeight(variety == null ? null : variety.getMinWeight())
                .maxWeight(variety == null ? null : variety.getMaxWeight())
                .minIsolationDays(variety == null ? null : variety.getMinIsolationDays())
                .toleranceMinBrix(variety == null ? null : variety.getToleranceMinBrix())
                .toleranceMaxBrix(variety == null ? null : variety.getToleranceMaxBrix())
                .toleranceMinWeight(variety == null ? null : variety.getToleranceMinWeight())
                .toleranceMaxWeight(variety == null ? null : variety.getToleranceMaxWeight())
                .startDate(batch.getStartDate())
                .expectedHarvestDate(batch.getExpectedHarvestDate())
                .actualHarvestDate(batch.getActualHarvestDate())
                .quantityPlanted(batch.getQuantityPlanted())
                .notes(batch.getNotes())
                .pollinationDate(pollinationDate)
                .createdBy(creator == null ? null : creator.getId())
                .createdByName(creator == null ? null : creator.getFullName())
                .assignedEngineerId(ownerEngineer == null ? null : ownerEngineer.getId())
                .assignedEngineerName(ownerEngineer == null ? null : ownerEngineer.getFullName())
                .assignedEngineerEmail(ownerEngineer == null ? null : ownerEngineer.getEmail())
                .assignedEngineerActive(ownerEngineer == null ? null : ownerEngineer.isActive())
                .workerCount(batchService.countAssignmentsByBatchIds(List.of(batch.getId())).getOrDefault(batch.getId(), 0L))
                .eventCount(batchService.countEvents(batch.getId()))
                .assignedUsers(batchService.findAssignments(batch.getId()).stream().map(BatchAssignment::getAssignee).map(this::toWorker).toList())
                .allowedNextEvents(allowedNextEvents)
                .version(batch.getVersion())
                .createdAt(batch.getCreatedAt())
                .updatedAt(batch.getUpdatedAt())
                .build();
    }

    private BatchListItemResponse toListItem(Batch batch, Long workerCount, Long pollinationDate) {
        Greenhouse greenhouse = batch.getGreenhouse();
        Variety variety = batch.getVariety();
        BatchStatus status = statusOf(batch);

        User ownerEngineer = batch.resolveOwnerEngineer();
        User creator = batch.getCreatedBy();

        return BatchListItemResponse.builder()
                .id(batch.getId())
                .batchCode(batch.getBatchCode())
                .status(status.name())
                .locked(status.isLocked())
                .greenhouseId(greenhouse == null ? null : greenhouse.getId())
                .greenhouseName(greenhouse == null ? null : greenhouse.getName())
                .varietyId(variety == null ? null : variety.getId())
                .varietyName(variety == null ? null : variety.getName())
                .startDate(batch.getStartDate())
                .expectedHarvestDate(batch.getExpectedHarvestDate())
                .actualHarvestDate(batch.getActualHarvestDate())
                .quantityPlanted(batch.getQuantityPlanted())
                .notes(batch.getNotes())
                .pollinationDate(pollinationDate)
                .createdBy(creator == null ? null : creator.getId())
                .createdByName(creator == null ? null : creator.getFullName())
                .assignedEngineerId(ownerEngineer == null ? null : ownerEngineer.getId())
                .assignedEngineerName(ownerEngineer == null ? null : ownerEngineer.getFullName())
                .assignedEngineerEmail(ownerEngineer == null ? null : ownerEngineer.getEmail())
                .assignedEngineerActive(ownerEngineer == null ? null : ownerEngineer.isActive())
                .workerCount(workerCount)
                .version(batch.getVersion())
                .createdAt(batch.getCreatedAt())
                .updatedAt(batch.getUpdatedAt())
                .build();
    }

    private WorkerSummaryResponse toWorker(User user) {
        return WorkerSummaryResponse.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .roles(user.getRoles().stream().map(role -> role.getRoleName().name()).toList())
                .build();
    }

    private String uniqueBatchCode(Greenhouse greenhouse, LocalDate startDate) {
        String ghToken = greenhouse.getId() != null ? "GH" + greenhouse.getId() : "GH";
        String base = "DL-" + ghToken + "-" + BATCH_CODE_DATE.format(startDate);
        String candidate = base;
        int suffix = 1;
        while (batchService.existsByBatchCode(candidate)) {
            suffix++;
            candidate = base + "-" + suffix;
        }
        return candidate;
    }

    private User requireActor(Long actorId) {
        if (actorId == null) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        return userService.findById(actorId)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));
    }

    private User requireEngineer(Long actorId) {
        User actor = requireActor(actorId);
        if (!hasRole(actor, RoleEnum.ENGINEER)) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        return actor;
    }

    private User requireAdmin(Long actorId) {
        User actor = requireActor(actorId);
        if (!hasRole(actor, RoleEnum.ADMIN)) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        return actor;
    }

    private void applyVisibilityScope(PageCriteria criteria, UserSecurityDetailsPrincipal principal) {
        criteria.setMineUserId(null);
        criteria.setOwnerEngineerId(null);
        if (hasSystemWideBatchReadRole(principal)) {
            return;
        }
        if (hasRole(principal, RoleEnum.ENGINEER)) {
            criteria.setOwnerEngineerId(principal.getId());
            return;
        }
        if (hasRole(principal, RoleEnum.FARMER)) {
            criteria.setMineUserId(principal.getId());
        }
    }

    private void ensureCanViewBatch(UserSecurityDetailsPrincipal principal, Batch batch) {
        if (hasSystemWideBatchReadRole(principal)) {
            return;
        }
        if (hasRole(principal, RoleEnum.ENGINEER)) {
            if (!batch.isOwnedByEngineer(principal.getId())) {
                throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
            }
            return;
        }
        if (hasRole(principal, RoleEnum.FARMER) && !batchService.isAssigned(batch.getId(), principal.getId())) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }
    }

    private void ensureBatchOwnerEngineer(Batch batch, Long actorId) {
        if (!batch.isOwnedByEngineer(actorId)) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }
    }

    private static boolean hasSystemWideBatchReadRole(UserSecurityDetailsPrincipal principal) {
        return hasRole(principal, RoleEnum.ADMIN)
                || hasRole(principal, RoleEnum.PACKER)
                || hasRole(principal, RoleEnum.QUALITY_CONTROL);
    }

    private UserSecurityDetailsPrincipal requirePrincipal() {
        UserSecurityDetailsPrincipal principal = currentUser.get();
        if (principal == null || principal.getId() == null) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        return principal;
    }

    private Long resolveActorId() {
        UserSecurityDetailsPrincipal principal = currentUser.get();
        if (principal == null || principal.getId() == null) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        return principal.getId();
    }

    private String resolveClientIp() {
        if (httpRequest == null) {
            return null;
        }
        String forwarded = httpRequest.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return httpRequest.getRemoteAddr();
    }

    private String resolveUserAgent() {
        return httpRequest != null ? httpRequest.getHeader("User-Agent") : null;
    }

    private static boolean hasRole(UserSecurityDetailsPrincipal principal, RoleEnum role) {
        return principal.hasRole(role.name());
    }

    private static boolean hasRole(User user, RoleEnum role) {
        return user.getRoles().stream().anyMatch(r -> r.getRoleName() == role);
    }

    private static BatchStatus statusOf(Batch batch) {
        return batch.getStatus() == null ? BatchStatus.DRAFT : batch.getStatus();
    }

    private AuditLog buildAuditLog(AuditLogParam param) {
        if (param == null) return null;
        return AuditLog.builder()
                .actor(param.getActorId() != null ? userService.findById(param.getActorId()).orElse(null) : null)
                .action(param.getAction())
                .entityType(param.getEntityType())
                .entityId(param.getEntityId())
                .changes(param.getChanges())
                .ipAddress(param.getIpAddress())
                .userAgent(param.getUserAgent())
                .timestamp(param.getTimestamp())
                .build();
    }

    @Override
    public BaseResponse<List<AuditLogResponse>> findHistory(Long batchId) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        ensureCanViewBatch(principal, batch);

        List<AuditLogResponse> history =
                auditLogService.findByEntityAndEntityId("batches", batchId, 100).stream()
                        .map(log -> AuditLogResponse.builder()
                                .id(log.getId())
                                .actorId(log.getActor() != null ? log.getActor().getId() : null)
                                .actorName(log.getActor() != null ? log.getActor().getFullName() : null)
                                .actorEmail(log.getActor() != null ? log.getActor().getEmail() : null)
                                .action(log.getAction())
                                .entityType(log.getEntityType())
                                .entityId(log.getEntityId())
                                .changes(log.getChanges())
                                .ipAddress(log.getIpAddress())
                                .userAgent(log.getUserAgent())
                                .timestamp(log.getTimestamp())
                                .createdAt(log.getCreatedAt())
                                .build())
                        .toList();

        return BaseResponse.build(history);
    }

    private String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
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

    private QcResponse toQcResponse(QcRecord record, String message) {
        return toQcResponse(record, message, null);
    }

    @SuppressWarnings("unchecked")
    private QcResponse toQcResponse(QcRecord record, String message, Long eventId) {
        Map<String, Object> testResults = Optional.ofNullable(
                        fromJson(record.getTestResults(), new TypeReference<Map<String, Object>>() {}))
                .orElse(Map.of());

        Long batchId = Optional.ofNullable(record.getBatch()).map(Batch::getId).orElse(null);
        String batchCode = Optional.ofNullable(record.getBatch()).map(Batch::getBatchCode).orElse(null);
        Variety variety = Optional.ofNullable(record.getBatch()).map(Batch::getVariety).orElse(null);
        Long startDateMs = Optional.ofNullable(record.getBatch()).map(Batch::getStartDate).orElse(null);
        Long expectedHarvestMs = Optional.ofNullable(record.getBatch()).map(Batch::getExpectedHarvestDate).orElse(null);
        Long daysSinceSowing = startDateMs != null
                ? ChronoUnit.DAYS.between(
                Instant.ofEpochMilli(startDateMs).atZone(ZoneId.systemDefault()).toLocalDate(),
                LocalDate.now())
                : null;

        Long inspectedById = Optional.ofNullable(record.getInspectedByUser()).map(User::getId).orElse(null);
        Long reviewedById = Optional.ofNullable(record.getReviewedByUser()).map(User::getId).orElse(null);
        String actorRef = inspectedById != null ? "usr_" + inspectedById : null;
        Map<String, Object> criteriaEvaluation = testResults.get("criteriaEvaluation") instanceof Map<?, ?> map
                ? (Map<String, Object>) map
                : null;

        return QcResponse.builder()
                .id(record.getId())
                .eventId(eventId)
                .batchId(batchId)
                .batchCode(batchCode)
                .status(record.getStatus())
                .sampleSize(record.getSampleSize())
                .passCount(record.getPassCount())
                .failCount(record.getFailCount())
                .avgBrix(asDouble(testResults.get("avgBrix")))
                .avgWeightKg(asDouble(testResults.get("avgWeightKg")))
                .minBrix(variety == null ? null : variety.getMinBrix())
                .maxBrix(variety == null ? null : variety.getMaxBrix())
                .minWeight(variety == null ? null : variety.getMinWeight())
                .maxWeight(variety == null ? null : variety.getMaxWeight())
                .minIsolationDays(variety == null ? null : variety.getMinIsolationDays())
                .toleranceMinBrix(variety == null ? null : variety.getToleranceMinBrix())
                .toleranceMaxBrix(variety == null ? null : variety.getToleranceMaxBrix())
                .toleranceMinWeight(variety == null ? null : variety.getToleranceMinWeight())
                .toleranceMaxWeight(variety == null ? null : variety.getToleranceMaxWeight())
                .passed(asBoolean(testResults.get("passed")))
                .attemptNumber(asInteger(testResults.get("attemptNumber")))
                .failureReason(asString(testResults.get("failureReason")))
                .quarantineDaysActual(asLong(testResults.get("quarantineDaysActual")))
                .quarantineDaysRequired(asInteger(testResults.get("quarantineDaysRequired")))
                .quarantineDaysDeficit(asInteger(testResults.get("quarantineDaysDeficit")))
                .brixSamples(asDoubleList(testResults.get("brixSamples")))
                .weightSamples(asDoubleList(testResults.get("weightSamples")))
                .photoHashes(asStringList(testResults.get("photoHashes")))
                .inspectedBy(inspectedById)
                .inspectedAt(record.getInspectedAt())
                .actorRef(actorRef)
                .adminDecision(asString(testResults.get("adminDecision")))
                .adminNote(asString(testResults.get("adminNote")))
                .reviewedBy(reviewedById)
                .reviewedAt(record.getReviewedAt())
                .systemSuggestedPassed(asBoolean(testResults.get("systemSuggestedPassed")))
                .expectedHarvestDate(expectedHarvestMs)
                .daysSinceSowing(daysSinceSowing)
                .criteriaEvaluation(criteriaEvaluation)
                .testResults(testResults)
                .notes(record.getNotes())
                .message(message)
                .build();
    }

    private static Long asLong(Object value) {
        return value instanceof Number n ? n.longValue() : null;
    }

    private static Double asDouble(Object value) {
        return value instanceof Number n ? n.doubleValue() : null;
    }

    private static Integer asInteger(Object value) {
        return value instanceof Number n ? n.intValue() : null;
    }

    private static Boolean asBoolean(Object value) {
        return value instanceof Boolean b ? b : null;
    }

    private static String asString(Object value) {
        return value != null ? value.toString() : null;
    }

    private static List<Double> asDoubleList(Object value) {
        if (!(value instanceof List<?> list)) return null;
        return list.stream().filter(Number.class::isInstance).map(v -> ((Number) v).doubleValue()).toList();
    }

    private static List<String> asStringList(Object value) {
        if (!(value instanceof List<?> list)) return null;
        return list.stream().filter(Objects::nonNull).map(Object::toString).toList();
    }

    private HarvestResponse toHarvestResponse(HarvestResult result) {
        Batch batch = result.batch();
        return HarvestResponse.builder()
                .batchId(batch.getId())
                .batchCode(batch.getBatchCode())
                .status(batch.getStatus() != null ? batch.getStatus().name() : null)
                .actualHarvestDate(batch.getActualHarvestDate())
                .estimatedQuantity(result.estimatedQuantity())
                .area(result.area())
                .eventHash(result.eventHash())
                .besuTxHash(result.besuTxHash())
                .besuBlockNumber(result.besuBlockNumber())
                .explorerUrl(result.explorerUrl())
                .message(result.message())
                .build();
    }
}
