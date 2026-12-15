package jakarta.ecofarm_backend.modules.event.facade.impl;

import jakarta.ecofarm_backend.common.dto.request.PageCriteria;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.RoleEnum;
import jakarta.ecofarm_backend.common.enums.TaskStatus;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.exception.PermissionDeniedException;
import jakarta.ecofarm_backend.common.exception.UnprocessableEntityException;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.BatchTask;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.BatchTaskService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.modules.event.dto.BatchTaskResponse;
import jakarta.ecofarm_backend.modules.event.dto.CompleteTaskRequest;
import jakarta.ecofarm_backend.modules.event.dto.CreateTaskRequest;
import jakarta.ecofarm_backend.modules.event.dto.EventRecordCommand;
import jakarta.ecofarm_backend.modules.event.facade.BatchTaskFacade;
import jakarta.ecofarm_backend.modules.event.facade.EventFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@ApplicationScoped
public class BatchTaskFacadeImpl implements BatchTaskFacade {

    private static final Set<EventType> QC_TASK_TYPES = EnumSet.of(
            EventType.START_SAMPLE_TESTING
    );
    private static final Set<EventType> FARMER_TASK_TYPES = EnumSet.of(
            EventType.SOWING,
            EventType.GROWTH_MILESTONE,
            EventType.VINE_TRAINING,
            EventType.TOPPING_PRUNING,
            EventType.FLOWER_SELECTION,
            EventType.POLLINATION,
            EventType.FRUIT_SELECTION,
            EventType.NETTING,
            EventType.SWEETENING_START,
            EventType.POLLINATION_ISOLATION,
            EventType.IRRIGATE,
            EventType.FERTILIZE_IRRIGATE,
            EventType.SPRAY_PESTICIDE,
            EventType.PRUNE_SHOOTS,
            EventType.NOTE
    );

    @Inject
    private BatchTaskService batchTaskService;

    @Inject
    private BatchService batchService;

    @Inject
    private UserService userService;

    @Inject
    private CultivationEventService cultivationEventService;

    @Inject
    private EventFacade eventFacade;

    @Inject
    private CurrentUserUtil currentUser;

    @Override
    @Transactional
    public BaseResponse<BatchTaskResponse> createTask(Long batchId, CreateTaskRequest request) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        User actor = requireUser(principal.getId());
        requireEngineer(principal);
        if (request.getTaskType() == EventType.BRIX_MEASUREMENT) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_SCHEMA_INVALID,
                    List.of("Đo Brix do bộ phận kiểm định thực hiện, không giao việc cho nông dân"));
        }

        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        if (!principal.hasRole(RoleEnum.ADMIN.name()) && !batch.isOwnedByEngineer(principal.getId())) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }
        if (isLocked(batch)) {
            throw new ConflictException(ErrorCode.BATCH_LOCKED);
        }

        User worker = userService.findById(request.getWorkerId())
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.WORKER_NOT_ASSIGNED));
        if (!worker.isActive()) {
            throw new ConflictException(ErrorCode.WORKER_INVALID_ROLE);
        }
        EventType taskType = request.getTaskType();
        if (QC_TASK_TYPES.contains(taskType)) {
            boolean isQc = worker.getRoles().stream().anyMatch(r -> r.getRoleName() == RoleEnum.QUALITY_CONTROL);
            if (!isQc) {
                throw new ConflictException(ErrorCode.WORKER_INVALID_ROLE);
            }
            validateQcTaskStage(taskType, batch);
        } else if (FARMER_TASK_TYPES.contains(taskType)) {
            boolean isFarmer = worker.getRoles().stream().anyMatch(r -> r.getRoleName() == RoleEnum.FARMER);
            if (!isFarmer) {
                throw new ConflictException(ErrorCode.WORKER_INVALID_ROLE);
            }
            if (!Boolean.TRUE.equals(batchService.isAssigned(batchId, worker.getId()))) {
                throw new ConflictException(ErrorCode.WORKER_NOT_ASSIGNED);
            }
            if (eventFacade != null) {
                eventFacade.validateStageForCreation(taskType, batch);
            }
        } else {
            throw new UnprocessableEntityException(ErrorCode.EVENT_SCHEMA_INVALID,
                    List.of("Loại công việc " + taskType + " không hỗ trợ giao việc"));
        }

        long now = System.currentTimeMillis();
        BatchTask task = BatchTask.builder()
                .batch(batch)
                .worker(worker)
                .taskType(request.getTaskType())
                .description(request.getDescription())
                .assignedBy(actor)
                .assignedAt(now)
                .dueDate(request.getDueDate())
                .status(TaskStatus.ASSIGNED)
                .build();
        batchTaskService.save(task);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("taskId", task.getId());
        data.put("taskType", task.getTaskType().name());
        data.put("workerId", worker.getId());
        data.put("assignedAt", now);
        if (request.getDueDate() != null) {
            data.put("dueDate", request.getDueDate());
        }
        if (request.getDescription() != null) {
            data.put("description", request.getDescription());
        }

        CultivationEvent event = eventFacade.record(EventRecordCommand.builder()
                .batchId(batchId)
                .eventType(EventType.TASK_ASSIGNED)
                .occurredAt(now)
                .data(data)
                .notes(request.getDescription())
                .actorId(principal.getId())
                .build());
        event.setReviewStatus(EventReviewStatus.APPROVED);
        event.setStatus(EventChainStatus.CONFIRMED);
        event.setReviewedBy(actor);
        event.setReviewedAt(now);
        cultivationEventService.save(event);

        task.setEvent(event);
        batchTaskService.save(task);

        return BaseResponse.build(toResponse(task));
    }

    @Override
    public BaseResponse<CursorPageResponse<BatchTaskResponse>> findTasks(Long batchId, Long lastIndex, TaskStatus status) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        Batch batch = batchService.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }

        boolean engineerOnly = principal.hasRole(RoleEnum.ENGINEER.name())
                && !principal.hasRole(RoleEnum.ADMIN.name())
                && !principal.hasRole(RoleEnum.PACKER.name())
                && !principal.hasRole(RoleEnum.QUALITY_CONTROL.name());
        if (engineerOnly && !batch.isOwnedByEngineer(principal.getId())) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }

        boolean farmerOnly = principal.hasRole(RoleEnum.FARMER.name())
                && !principal.hasRole(RoleEnum.ENGINEER.name())
                && !principal.hasRole(RoleEnum.ADMIN.name())
                && !principal.hasRole(RoleEnum.PACKER.name())
                && !principal.hasRole(RoleEnum.QUALITY_CONTROL.name());
        if (farmerOnly
                && !Boolean.TRUE.equals(batchService.isAssigned(batchId, principal.getId()))) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }

        boolean qcOnly = principal.hasRole(RoleEnum.QUALITY_CONTROL.name())
                && !principal.hasRole(RoleEnum.ENGINEER.name())
                && !principal.hasRole(RoleEnum.ADMIN.name())
                && !principal.hasRole(RoleEnum.PACKER.name())
                && !principal.hasRole(RoleEnum.FARMER.name());

        Long cursor = lastIndex == null || lastIndex <= 0 ? null : lastIndex;
        Long workerId = farmerOnly || qcOnly ? principal.getId() : null;
        List<BatchTask> tasks = batchTaskService.findPage(batchId, workerId, cursor, status, PageCriteria.LENGTH + 1);
        boolean hasMore = tasks.size() > PageCriteria.LENGTH;
        List<BatchTask> page = hasMore ? tasks.subList(0, PageCriteria.LENGTH) : tasks;
        Long nextIndex = page.isEmpty() ? null : page.get(page.size() - 1).getId();
        List<BatchTaskResponse> content = page.stream().map(this::toResponse).toList();
        return BaseResponse.build(new CursorPageResponse<>(content, nextIndex, hasMore));
    }

    @Override
    @Transactional
    public BaseResponse<BatchTaskResponse> completeTask(Long taskId, CompleteTaskRequest request) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        BatchTask task = batchTaskService.findById(taskId)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.TASK_NOT_FOUND));
        if (task.getWorker() == null || !task.getWorker().getId().equals(principal.getId())) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        if (task.getStatus() != TaskStatus.ASSIGNED) {
            throw new ConflictException(ErrorCode.TASK_ALREADY_COMPLETED);
        }
        long now = System.currentTimeMillis();
        long occurredAt = parseOccurredAt(request.getOccurredAt(), now);

        Batch batch = task.getBatch();
        if (isLocked(batch)) {
            throw new ConflictException(ErrorCode.BATCH_LOCKED);
        }
        eventFacade.validateStageForCreation(task.getTaskType(), batch);

        CultivationEvent event = eventFacade.record(EventRecordCommand.builder()
                .batchId(batch.getId())
                .eventType(task.getTaskType())
                .occurredAt(occurredAt)
                .data(request.getData())
                .notes(request.getNotes())
                .actorId(principal.getId())
                .build());

        eventFacade.advanceBatchStage(task.getTaskType(), batch, occurredAt);

        task.setCompletedAt(now);
        task.setStatus(TaskStatus.COMPLETED);
        task.setCompletionEvent(event);
        batchTaskService.save(task);

        return BaseResponse.build(toResponse(task));
    }

    @Override
    @Transactional
    public BaseResponse<Boolean> cancelTask(Long taskId, String reason) {
        UserSecurityDetailsPrincipal principal = requirePrincipal();
        requireEngineer(principal);
        BatchTask task = batchTaskService.findById(taskId)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.TASK_NOT_FOUND));
        if (!principal.hasRole(RoleEnum.ADMIN.name())
                && task.getBatch() != null
                && !task.getBatch().isOwnedByEngineer(principal.getId())) {
            throw new PermissionDeniedException(ErrorCode.BATCH_NOT_ASSIGNED);
        }
        if (task.getStatus() != TaskStatus.ASSIGNED) {
            throw new ConflictException(ErrorCode.TASK_ALREADY_COMPLETED);
        }
        task.setStatus(TaskStatus.CANCELLED);
        String note = reason == null || reason.isBlank() ? null : "Hủy: " + reason.trim();
        if (note != null) {
            task.setDescription(task.getDescription() == null || task.getDescription().isBlank()
                    ? note
                    : task.getDescription() + " · " + note);
        }
        batchTaskService.save(task);
        return BaseResponse.build(Boolean.TRUE);
    }

    @Override
    @Transactional
    public void autoCompleteTasksForBatch(Long batchId, EventType taskType) {
        long now = System.currentTimeMillis();
        batchTaskService.findByBatchAndStatus(batchId, TaskStatus.ASSIGNED).stream()
                .filter(task -> task.getTaskType() == taskType)
                .forEach(task -> {
                    task.setStatus(TaskStatus.COMPLETED);
                    task.setCompletedAt(now);
                    batchTaskService.save(task);
                });
    }

    private BatchTaskResponse toResponse(BatchTask task) {
        return BatchTaskResponse.builder()
                .id(task.getId())
                .batchId(task.getBatch() == null ? null : task.getBatch().getId())
                .workerId(task.getWorker() == null ? null : task.getWorker().getId())
                .workerName(task.getWorker() == null ? null : task.getWorker().getFullName())
                .taskType(task.getTaskType() == null ? null : task.getTaskType().name())
                .description(task.getDescription())
                .assignedById(task.getAssignedBy() == null ? null : task.getAssignedBy().getId())
                .assignedAt(toIso(task.getAssignedAt()))
                .dueDate(toIso(task.getDueDate()))
                .completedAt(toIso(task.getCompletedAt()))
                .status(task.getStatus() == null ? null : task.getStatus().name())
                .eventId(task.getEvent() == null ? null : task.getEvent().getId())
                .completionEventId(task.getCompletionEvent() == null ? null : task.getCompletionEvent().getId())
                .build();
    }

    private static String toIso(Long epochMillis) {
        return epochMillis == null ? null : Instant.ofEpochMilli(epochMillis).toString();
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

    private void validateQcTaskStage(EventType taskType, Batch batch) {
        BatchStatus status = batch.getStatus() == null ? BatchStatus.DRAFT : batch.getStatus();
        if (taskType == EventType.START_SAMPLE_TESTING
                && status != BatchStatus.QUARANTINE
                && status != BatchStatus.SAMPLE_TESTING) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                    List.of("Lấy mẫu kiểm định chỉ giao khi lô đang cách ly (QUARANTINE) hoặc lấy mẫu (SAMPLE_TESTING)"));
        }
        if (taskType == EventType.HARVEST && status != BatchStatus.SAMPLE_TESTING) {
            throw new UnprocessableEntityException(ErrorCode.EVENT_ORDER_INVALID,
                    List.of("Thu hoạch chỉ giao khi lô đang ở giai đoạn kiểm định (SAMPLE_TESTING)"));
        }
    }

    private UserSecurityDetailsPrincipal requirePrincipal() {
        UserSecurityDetailsPrincipal principal = currentUser.get();
        if (principal == null || principal.getId() == null) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
        return principal;
    }

    private User requireUser(Long id) {
        return userService.findById(id)
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.USER_NOT_FOUND));
    }

    private void requireEngineer(UserSecurityDetailsPrincipal principal) {
        if (!principal.hasRole(RoleEnum.ENGINEER.name())) {
            throw new PermissionDeniedException(ErrorCode.PERMISSION_DENIED);
        }
    }

    private boolean isLocked(Batch batch) {
        BatchStatus status = batch.getStatus() == null ? BatchStatus.DRAFT : batch.getStatus();
        return status.isLocked();
    }
}
