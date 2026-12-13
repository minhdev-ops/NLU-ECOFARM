package jakarta.ecofarm_backend.modules.packaging;

import jakarta.ecofarm_backend.common.annotation.RequireRoles;
import jakarta.ecofarm_backend.common.dto.ActorContext;
import jakarta.ecofarm_backend.common.dto.response.BaseResponse;
import jakarta.ecofarm_backend.common.dto.response.CursorPageResponse;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.modules.packaging.dto.ActivateBatchRequest;
import jakarta.ecofarm_backend.modules.packaging.dto.ActivateResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.ExportedBatchCriteria;
import jakarta.ecofarm_backend.modules.packaging.dto.ExportedBatchResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.ExportQrLabelsRequest;
import jakarta.ecofarm_backend.modules.packaging.dto.ExtraQrRequest;
import jakarta.ecofarm_backend.modules.packaging.dto.ExtraQrResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.QrCodeListResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.QrExportHistoryResponse;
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

@Path("/v1/batches")
@Tag(name = "Packaging", description = "Kích hoạt lô, sinh mã QR và xuất tem in")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class PackagingResource {

    @Inject
    private PackagingFacade packagingFacade;

    @Context
    private SecurityContext securityContext;

    @Context
    private HttpServletRequest httpRequest;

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
        BaseResponse<ActivateResponse> result = packagingFacade.activateBatch(
                batchId, request, resolveActor());
        return Response.status(Response.Status.ACCEPTED).entity(result).build();
    }

    @GET
    @Path("/{batchId}/qr/label")
    @RequireRoles({"PACKER", "ENGINEER", "ADMIN", "QUALITY_CONTROL", "USER"})
    @Operation(summary = "Lấy URL tem QR đã ký cho web xem trước", description = "Trả đúng URL /t/{code 24 ký tự}?p=...&s=... mà app Flutter xác thực. Tem chưa có sẽ được sinh và ký theo Merkle snapshot của lô.")
    public BaseResponse<QrLabelResponse> getQrLabel(@PathParam("batchId") Long batchId, @QueryParam("serial") @DefaultValue("1") Integer serial) {
        return packagingFacade.previewQrLabel(batchId, serial);
    }

    @GET
    @Path("/{batchId}/qr")
    @RequireRoles({"PACKER", "ENGINEER", "ADMIN", "QUALITY_CONTROL", "USER"})
    @Produces({"application/pdf", "text/plain", "text/csv", MediaType.APPLICATION_JSON})
    @Operation(
            summary = "Sinh mã QR và xuất tệp in tem (PDF / ZPL / CSV)",
            description = "Chỉ lô ACTIVE mới được in. Lần đầu sinh QR cho từng đơn vị; reprint=true giữ nguyên mã cũ, đánh dấu reprint và ghi audit."
    )
    public Response exportQrLabels(
            @PathParam("batchId") Long batchId,
            @QueryParam("reprint") @DefaultValue("false") boolean reprint,
            @QueryParam("fromSerial") Integer fromSerial,
            @QueryParam("toSerial") Integer toSerial,
            @QueryParam("format") @DefaultValue("pdf") String format) {
        ExportQrLabelsRequest exportRequest = ExportQrLabelsRequest.builder()
                .reprint(reprint)
                .fromSerial(fromSerial)
                .toSerial(toSerial)
                .format(format)
                .build();
        byte[] content = packagingFacade.exportQrLabels(
                batchId, exportRequest, resolveActor());

        String normalized = format == null ? "pdf" : format.trim().toLowerCase();
        String mediaType;
        String ext;
        switch (normalized) {
            case "zpl" -> {
                mediaType = "text/plain; charset=UTF-8";
                ext = "zpl";
            }
            case "csv" -> {
                mediaType = "text/csv; charset=UTF-8";
                ext = "csv";
            }
            default -> {
                mediaType = "application/pdf";
                ext = "pdf";
            }
        }

        return Response.ok(content, mediaType)
                .header("Content-Disposition", "attachment; filename=\"batch-" + batchId + "-qr." + ext + "\"")
                .build();
    }

    @GET
    @Path("/{batchId}/qr/codes")
    @RequireRoles({"PACKER", "ENGINEER", "ADMIN", "QUALITY_CONTROL", "USER"})
    @Operation(
            summary = "Liệt kê toàn bộ tem QR của lô (1 tem/đơn vị đóng gói)",
            description = "Trả đủ danh sách tem theo unitCount của package; tem chưa có sẽ được sinh và ký theo Merkle snapshot của lô."
    )
    public BaseResponse<java.util.List<QrLabelResponse>> listQrLabels(@PathParam("batchId") Long batchId) {
        return packagingFacade.listQrLabels(batchId);
    }

    @GET
    @Path("/{batchId}/qr/codes/page")
    @RequireRoles({"PACKER", "ENGINEER", "ADMIN", "QUALITY_CONTROL"})
    @Operation(
            summary = "Danh sách tem QR của lô (phân trang, chỉ đọc)",
            description = "Dùng cho màn hình 'Danh sách mã QR đã tạo'. Không tự sinh tem: tem chỉ được tạo khi in hoặc khi thêm tem có lý do."
    )
    public BaseResponse<QrCodeListResponse> findQrCodesPage(
            @PathParam("batchId") Long batchId,
            @QueryParam("page") @DefaultValue("0") Integer page,
            @QueryParam("size") @DefaultValue("20") Integer size,
            @QueryParam("keyword") String keyword) {
        return packagingFacade.findQrCodesPage(batchId, page, size, keyword);
    }

    @POST
    @Path("/{batchId}/qr/extra")
    @RequireRoles({"PACKER"})
    @Operation(
            summary = "Sinh thêm tem QR vượt số đơn vị khai báo",
            description = "Sinh thêm tem mới khi có lý do hợp lệ và ghi nhận audit log (FR-PCK-005)."
    )
    public BaseResponse<ExtraQrResponse> generateExtraQrCodes(
            @PathParam("batchId") Long batchId,
            @Valid ExtraQrRequest request) {
        return packagingFacade.generateExtraQrCodes(
                batchId, request, resolveActor());
    }

    @GET
    @Path("/exported")
    @RequireRoles({"PACKER", "ENGINEER", "ADMIN", "QUALITY_CONTROL"})
    @Operation(
            summary = "Danh sách lô đã xuất ra thị trường",
            description = "Lô đã kích hoạt/xuất tem (ACTIVE, SHIPPED) kèm số tem phát hành, đã in, chưa in, số lần in lại và trạng thái neo blockchain."
    )
    public BaseResponse<CursorPageResponse<ExportedBatchResponse>> findExportedBatches(
            @BeanParam ExportedBatchCriteria criteria) {
        return packagingFacade.findExportedBatches(criteria);
    }

    @GET
    @Path("/{batchId}/qr/export-history")
    @RequireRoles({"PACKER", "ENGINEER", "ADMIN", "QUALITY_CONTROL"})
    @Operation(
            summary = "Lịch sử xuất/in tem QR của lô",
            description = "Các lần sinh/in/in lại tem (QR_GENERATED, QR_REPRINT) kèm người thực hiện và định dạng file."
    )
    public BaseResponse<java.util.List<QrExportHistoryResponse>>
    findQrExportHistory(@PathParam("batchId") Long batchId) {
        return packagingFacade.findQrExportHistory(batchId);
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

    private String resolveActorName() {
        Principal principal = securityContext != null ? securityContext.getUserPrincipal() : null;
        return principal != null ? principal.getName() : null;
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
