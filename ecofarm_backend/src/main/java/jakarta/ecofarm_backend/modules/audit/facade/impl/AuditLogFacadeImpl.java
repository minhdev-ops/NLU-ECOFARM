package jakarta.ecofarm_backend.modules.audit.facade.impl;

import jakarta.ecofarm_backend.common.dto.request.AuditLogCriteria;
import jakarta.ecofarm_backend.common.dto.response.AuditLogResponse;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.PageResponse;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.AuditLog;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.service.AuditLogService;
import jakarta.ecofarm_backend.modules.audit.facade.AuditLogFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;

@ApplicationScoped
public class AuditLogFacadeImpl implements AuditLogFacade {

    @Inject
    private AuditLogService auditLogService;

    @Override
    public BaseResponse<PageResponse<AuditLogResponse>> findLogs(AuditLogCriteria criteria) {
        List<AuditLog> logs = auditLogService.search(criteria);
        long total = auditLogService.count(criteria);
        List<AuditLogResponse> content = logs.stream().map(this::toResponse).toList();
        return BaseResponse.build(new PageResponse<>(
                content, criteria.pageIndex(), criteria.pageSize(), total));
    }

    @Override
    public BaseResponse<AuditLogResponse> findLog(Long id) {
        AuditLog log = auditLogService.findById(id);
        if (log == null) {
            throw new EntityNotFoundException(ErrorCode.AUDIT_LOG_NOT_FOUND);
        }
        return BaseResponse.build(toResponse(log));
    }

    @Override
    public BaseResponse<AuditLogFilterOptions> findFilterOptions() {
        return BaseResponse.build(new AuditLogFilterOptions(
                auditLogService.findDistinctActions(),
                auditLogService.findDistinctEntities()));
    }

    private AuditLogResponse toResponse(AuditLog log) {
        User actor = log.getActor();
        return AuditLogResponse.builder()
                .id(log.getId())
                .actorId(actor != null ? actor.getId() : null)
                .actorName(actor != null ? actor.getFullName() : null)
                .actorEmail(actor != null ? actor.getEmail() : null)
                .action(log.getAction())
                .entityType(log.getEntityType())
                .entityId(log.getEntityId())
                .changes(log.getChanges())
                .ipAddress(log.getIpAddress())
                .userAgent(log.getUserAgent())
                .timestamp(log.getTimestamp())
                .createdAt(log.getCreatedAt())
                .build();
    }
}
