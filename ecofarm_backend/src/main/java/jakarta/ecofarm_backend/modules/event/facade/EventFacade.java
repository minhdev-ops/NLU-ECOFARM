package jakarta.ecofarm_backend.modules.event.facade;

import jakarta.ecofarm_backend.modules.event.dto.AmendEventRequest;
import jakarta.ecofarm_backend.modules.event.dto.CreateEventRequest;
import jakarta.ecofarm_backend.modules.event.dto.EventRecordCommand;
import jakarta.ecofarm_backend.modules.event.dto.ReassignApproverRequest;
import jakarta.ecofarm_backend.modules.event.dto.RejectEventRequest;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.modules.event.dto.EventResponse;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;

public interface EventFacade {
    CultivationEvent record(EventRecordCommand command);

    BaseResponse<EventResponse> createEvent(Long batchId, CreateEventRequest request);

    void validateStageForCreation(EventType type, Batch batch);

    void advanceBatchStage(EventType type, Batch batch, long occurredAt);

    BaseResponse<CursorPageResponse<EventResponse>> findEvents(Long batchId, Long lastIndex, EventReviewStatus reviewStatus);

    BaseResponse<CursorPageResponse<EventResponse>> findReviewQueue(Long lastIndex, Long greenhouseId, EventReviewStatus reviewStatus);

    BaseResponse<Long> countReviewQueue(Long greenhouseId, EventReviewStatus reviewStatus);

    BaseResponse<EventResponse> findEvent(Long id);

    BaseResponse<EventResponse> approve(Long id);

    BaseResponse<EventResponse> reject(Long id, RejectEventRequest request);

    BaseResponse<EventResponse> reassignApprover(Long id, ReassignApproverRequest request);

    BaseResponse<EventResponse> amend(Long id, AmendEventRequest request);

    BaseResponse<EventResponse> convertEventToTask(Long id);
}
