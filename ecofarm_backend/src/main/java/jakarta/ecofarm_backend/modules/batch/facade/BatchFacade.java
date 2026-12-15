package jakarta.ecofarm_backend.modules.batch.facade;

import jakarta.ecofarm_backend.common.dto.request.PageCriteria;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.modules.batch.dto.AssignWorkersRequest;
import jakarta.ecofarm_backend.modules.batch.dto.CreateBatchRequest;
import jakarta.ecofarm_backend.modules.batch.dto.HarvestRequest;
import jakarta.ecofarm_backend.modules.batch.dto.RecordQcRequest;
import jakarta.ecofarm_backend.modules.batch.dto.ReviewQcRequest;
import jakarta.ecofarm_backend.modules.batch.dto.BatchDetailResponse;
import jakarta.ecofarm_backend.modules.batch.dto.BatchListItemResponse;
import jakarta.ecofarm_backend.modules.batch.dto.HarvestResponse;
import jakarta.ecofarm_backend.modules.batch.dto.QcResponse;
import jakarta.ecofarm_backend.modules.batch.dto.ReassignBatchEngineerRequest;
import jakarta.ecofarm_backend.modules.batch.dto.TransitionBatchStatusRequest;
import jakarta.ecofarm_backend.modules.batch.dto.UpdateBatchRequest;
import jakarta.ecofarm_backend.common.dto.response.AuditLogResponse;
import jakarta.ecofarm_backend.common.dto.response.WorkerSummaryResponse;

import java.util.List;

public interface BatchFacade {

    BaseResponse<CursorPageResponse<BatchListItemResponse>> findBatchesByCriteria(PageCriteria criteria);

    BaseResponse<Long> countBatches(PageCriteria criteria);

    BaseResponse<BatchDetailResponse> findBatchDetail(Long batchId);

    BaseResponse<BatchDetailResponse> createBatch(CreateBatchRequest request);

    BaseResponse<BatchDetailResponse> updateBatch(Long batchId, UpdateBatchRequest request);

    BaseResponse<BatchDetailResponse> reassignEngineer(Long batchId, ReassignBatchEngineerRequest request);

    BaseResponse<Boolean> deleteBatch(Long batchId);

    BaseResponse<BatchDetailResponse> transitionStatus(Long batchId, TransitionBatchStatusRequest request);

    BaseResponse<CursorPageResponse<WorkerSummaryResponse>> findBatchWorkers(Long lastIndex, String role);

    BaseResponse<CursorPageResponse<WorkerSummaryResponse>> findAssignedWorkersByBatchId(Long batchId, Long lastIndex);

    BaseResponse<Boolean> addWorkers(Long batchId, AssignWorkersRequest request);

    BaseResponse<Boolean> removeWorkers(Long batchId, AssignWorkersRequest request);

    BaseResponse<QcResponse> recordQc(Long batchId, RecordQcRequest request);

    BaseResponse<QcResponse> reviewQc(Long batchId, ReviewQcRequest request);

    BaseResponse<QcResponse> getLatestQc(Long batchId);

    BaseResponse<HarvestResponse> harvestBatch(Long batchId, HarvestRequest request);

    BaseResponse<List<AuditLogResponse>> findHistory(Long batchId);
}
