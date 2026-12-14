package jakarta.ecofarm_backend.modules.batch;

import jakarta.ecofarm_backend.common.annotation.RequireRoles;
import jakarta.ecofarm_backend.common.dto.request.PageCriteria;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.modules.batch.dto.AssignWorkersRequest;
import jakarta.ecofarm_backend.modules.batch.dto.CreateBatchRequest;
import jakarta.ecofarm_backend.modules.batch.dto.HarvestRequest;
import jakarta.ecofarm_backend.modules.batch.dto.QcResponse;
import jakarta.ecofarm_backend.modules.batch.dto.ReassignBatchEngineerRequest;
import jakarta.ecofarm_backend.modules.batch.dto.RecordQcRequest;
import jakarta.ecofarm_backend.modules.batch.dto.ReviewQcRequest;
import jakarta.ecofarm_backend.modules.batch.dto.TransitionBatchStatusRequest;
import jakarta.ecofarm_backend.modules.batch.dto.BatchDetailResponse;
import jakarta.ecofarm_backend.modules.batch.dto.BatchListItemResponse;
import jakarta.ecofarm_backend.modules.batch.dto.HarvestResponse;
import jakarta.ecofarm_backend.modules.batch.dto.QcResponse;
import jakarta.ecofarm_backend.modules.batch.dto.UpdateBatchRequest;
import jakarta.ecofarm_backend.common.dto.response.AuditLogResponse;
import jakarta.ecofarm_backend.common.dto.response.WorkerSummaryResponse;
import jakarta.ecofarm_backend.modules.batch.facade.BatchFacade;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.ws.rs.BeanParam;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;

@Path("/v1/batches")
@Tag(name = "Batch", description = "Quản lý lô canh tác")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class BatchResource {

    @Inject
    private BatchFacade batchFacade;

    @GET
    @RequireRoles({"ADMIN", "ENGINEER", "FARMER", "PACKER", "QUALITY_CONTROL"})
    public BaseResponse<CursorPageResponse<BatchListItemResponse>> findBatchesByCriteria(@BeanParam PageCriteria criteria) {
        return batchFacade.findBatchesByCriteria(criteria);
    }

    @GET
    @Path("/statistics")
    @RequireRoles({"ADMIN", "ENGINEER", "FARMER", "PACKER", "QUALITY_CONTROL"})
    public BaseResponse<Long> countBatchesByCriteria(@BeanParam PageCriteria criteria) {
        return batchFacade.countBatches(criteria);
    }

    @GET
    @Path("/workers")
    @RequireRoles({"ADMIN", "ENGINEER", "PACKER", "QUALITY_CONTROL"})
    public BaseResponse<CursorPageResponse<WorkerSummaryResponse>> findBatchWorkers(@QueryParam("lastIndex") Long lastIndex,
                                                                                   @QueryParam("role") String role) {
        return batchFacade.findBatchWorkers(lastIndex, role);
    }

    @GET
    @Path("/{id}")
    @RequireRoles({"ADMIN", "ENGINEER", "FARMER", "PACKER", "QUALITY_CONTROL"})
    public BaseResponse<BatchDetailResponse> findBatchDetail(@PathParam("id") Long id) {
        return batchFacade.findBatchDetail(id);
    }

    @GET
    @Path("/{id}/history")
    @RequireRoles({"ADMIN", "ENGINEER", "PACKER", "QUALITY_CONTROL"})
    public BaseResponse<List<AuditLogResponse>> findHistory(@PathParam("id") Long id) {
        return batchFacade.findHistory(id);
    }

    @GET
    @Path("/{id}/workers")
    @RequireRoles({"ADMIN", "ENGINEER", "FARMER"})
    public BaseResponse<CursorPageResponse<WorkerSummaryResponse>> findAssignedWorkersByBatchId(@PathParam("id") Long id, @QueryParam("lastIndex") Long lastIndex) {
        return batchFacade.findAssignedWorkersByBatchId(id, lastIndex);
    }

    @POST
    @Path("/{id}/workers")
    @RequireRoles({"ENGINEER"})
    public BaseResponse<Boolean> addWorkers(@PathParam("id") Long id, @Valid AssignWorkersRequest request) {
        return batchFacade.addWorkers(id, request);
    }

    @DELETE
    @Path("/{id}/workers")
    @RequireRoles({"ENGINEER"})
    public BaseResponse<Boolean> removeWorkers(@PathParam("id") Long id, @Valid AssignWorkersRequest request) {
        return batchFacade.removeWorkers(id, request);
    }

    @POST
    @RequireRoles({"ENGINEER"})
    public Response createBatch(@Valid CreateBatchRequest request) {
        return Response.status(Response.Status.CREATED).entity(batchFacade.createBatch(request)).build();
    }

    @PATCH
    @Path("/{id}")
    @RequireRoles({"ENGINEER"})
    public BaseResponse<BatchDetailResponse> updateBatch(@PathParam("id") @Positive Long id, @Valid UpdateBatchRequest request) {
        return batchFacade.updateBatch(id, request);
    }

    @PATCH
    @Path("/{id}/engineer")
    @RequireRoles({"ADMIN"})
    public BaseResponse<BatchDetailResponse> reassignEngineer(@PathParam("id") @Positive Long id,
                                                              @Valid ReassignBatchEngineerRequest request) {
        return batchFacade.reassignEngineer(id, request);
    }

    @DELETE
    @Path("/{id}")
    @RequireRoles({"ENGINEER"})
    public BaseResponse<Boolean> deleteBatch(@PathParam("id") @Positive Long id) {
        return batchFacade.deleteBatch(id);
    }

    @POST
    @Path("/{id}/status")
    @RequireRoles({"ENGINEER"})
    public BaseResponse<BatchDetailResponse> transitionStatus(@PathParam("id") @Positive Long id,
                                                              @Valid TransitionBatchStatusRequest request) {
        return batchFacade.transitionStatus(id, request);
    }

    @POST
    @Path("/{id}/qc")
    @RequireRoles({"ENGINEER", "QUALITY_CONTROL"})
    public BaseResponse<QcResponse> recordQc(@PathParam("id") @Positive Long id, @Valid RecordQcRequest request) {
        return batchFacade.recordQc(id, request);
    }

    @GET
    @Path("/{id}/qc")
    @RequireRoles({"ENGINEER", "QUALITY_CONTROL", "ADMIN", "USER"})
    public BaseResponse<QcResponse> getLatestQc(@PathParam("id") @Positive Long id) {
        return batchFacade.getLatestQc(id);
    }

    @POST
    @Path("/{id}/qc/review")
    @RequireRoles({"ADMIN", "ENGINEER", "QUALITY_CONTROL"})
    public BaseResponse<QcResponse> reviewQc(@PathParam("id") @Positive Long id, @Valid ReviewQcRequest request) {
        return batchFacade.reviewQc(id, request);
    }

    @POST
    @Path("/{id}/harvest")
    @RequireRoles({"ENGINEER", "QUALITY_CONTROL"})
    public BaseResponse<HarvestResponse> harvestBatch(@PathParam("id") @Positive Long id, @Valid HarvestRequest request) {
        return batchFacade.harvestBatch(id, request);
    }
}
