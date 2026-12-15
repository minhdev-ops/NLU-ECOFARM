package jakarta.ecofarm_backend.modules.packaging;

import jakarta.ecofarm_backend.common.annotation.RequireRoles;
import jakarta.ecofarm_backend.common.dto.ActorContext;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.modules.packaging.dto.ActivateBatchRequest;
import jakarta.ecofarm_backend.modules.packaging.dto.ActivateResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.QrLabelResponse;
import jakarta.ecofarm_backend.modules.packaging.facade.PackagingFacade;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.security.Principal;
import java.util.List;

@Path("/v2/batches")
@Tag(name = "Packaging", description = "Kích hoạt lô, sinh mã QR và xuất tem in")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class PackagingV2Resource {

    @Inject
    private PackagingFacade packagingFacade;

    @Context
    private SecurityContext securityContext;

    @Context
    private HttpServletRequest httpRequest;

    @GET
    @Path("/{batchId}/qr/codes")
    @RequireRoles({"PACKER", "ENGINEER", "ADMIN", "QUALITY_CONTROL", "USER"})
    @Operation(
            summary = "Liệt kê toàn bộ tem QR của lô theo danh sách trái (1 dòng/trái dùng chung 1 mã QR)",
            description = "Trả đủ danh sách theo unitCount từ bảng fruits (serial 1..unitCount) gắn với mã QR chung của lô."
    )
    public BaseResponse<List<QrLabelResponse>> listQrLabels(@PathParam("batchId") Long batchId) {
        return packagingFacade.listQrLabelsV2(batchId);
    }

    @POST
    @Path("/{batchId}/activate")
    @RequireRoles({"PACKER", "ENGINEER", "ADMIN"})
    @Operation(
            summary = "Kích hoạt lô và bắt đầu neo blockchain",
            description = "Kiểm tra điều kiện (FR-PCK-001), tạo package, dựng Merkle tree và lưu snapshot, chuyển ANCHORING, tạo outbox + anchor trong cùng một transaction."
    )
    public Response activateBatch(
            @PathParam("batchId") Long batchId,
            @Valid ActivateBatchRequest request) {
        BaseResponse<ActivateResponse> result = packagingFacade.activateBatchV2(
                batchId, request, resolveActor());
        return Response.status(Response.Status.ACCEPTED).entity(result).build();
    }


    private String resolveActorName() {
        Principal principal = securityContext != null ? securityContext.getUserPrincipal() : null;
        return principal != null ? principal.getName() : null;
    }


    private ActorContext resolveActor() {
        return ActorContext.builder()
                .actorId(resolveActorId())
                .actorName(resolveActorName())
                .ipAddr(resolveClientIp())
                .build();
    }

    private Long resolveActorId() {
        Principal principal = securityContext != null ? securityContext.getUserPrincipal() : null;
        if (principal instanceof UserSecurityDetailsPrincipal details) {
            return details.getId();
        }
        return null;
    }


    private String resolveClientIp() {
        if (httpRequest == null) return null;
        String forwarded = httpRequest.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return httpRequest.getRemoteAddr();
    }


}
