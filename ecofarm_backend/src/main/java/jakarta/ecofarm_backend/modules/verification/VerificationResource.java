package jakarta.ecofarm_backend.modules.verification;

import jakarta.ecofarm_backend.modules.verification.dto.OnChainLedgerData;
import jakarta.ecofarm_backend.modules.verification.dto.PublicTrace;
import jakarta.ecofarm_backend.modules.verification.dto.TraceLedgerResponse;
import jakarta.ecofarm_backend.modules.verification.dto.VerifyResult;
import jakarta.ecofarm_backend.modules.verification.facade.TraceFacade;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Pattern;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/v1/block-chain")
@Tag(name = "Verification", description = "Tra cứu nguồn gốc công khai và xác thực dữ liệu chuỗi")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class VerificationResource {

    @Inject
    private TraceFacade traceFacade;

    @Context
    private HttpServletRequest servletRequest;

    @GET
    @Path("/public/trace/{code}")
    @Operation(summary = "Tra cứu nguồn gốc công khai", description = "Truy xuất thông tin lô hàng, chứng nhận VietGAP, nhật ký canh tác và bằng chứng neo blockchain qua mã tem QR hoặc mã lô")
    public PublicTrace getPublicTrace(@PathParam("code") String code) {
        return this.traceFacade.getTrace(code,
                resolveClientIp(), resolveUserAgent());
    }

    @POST
    @Path("/public/trace/{code}/verify")
    @Operation(summary = "Đối soát xác thực chuỗi", description = "Kiểm tra tính toàn vẹn của dữ liệu bằng cách so khớp Merkle root được tính toán với Merkle root đã neo on-chain")
    public VerifyResult verifyTrace(@PathParam("code") String code) {
        return this.traceFacade.verifyTrace(code);
    }

    @GET
    @Path("/public/trace/{code}/ledger")
    @Operation(summary = "Đọc dữ liệu trực tiếp từ sổ cái on-chain theo txHash", description = "Lấy txHash của lô (Polygon & Besu) và từng sự kiện canh tác để đọc payload gốc đã ghi trên sổ cái blockchain")
    public TraceLedgerResponse getPublicTraceLedger(@PathParam("code") String code) {
        return this.traceFacade.getLedger(code);
    }

    @GET
    @Path("/public/ledger/tx/{txHash}")
    @Operation(summary = "Tra cứu giao dịch trực tiếp từ sổ cái", description = "Đọc và giải mã input calldata của một giao dịch trên Besu hoặc Polygon")
    public OnChainLedgerData inspectTransaction(
            @PathParam("txHash") @Pattern(regexp = "^0x[0-9a-fA-F]{64}$", message = "txHash không hợp lệ") String txHash,
            @QueryParam("chain") @DefaultValue("besu") String chain) {
        return this.traceFacade.getTransactionOnChain(txHash, chain);
    }

    private String resolveClientIp() {
        if (servletRequest == null) return null;
        String forwarded = servletRequest.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return servletRequest.getRemoteAddr();
    }

    private String resolveUserAgent() {
        return servletRequest != null ? servletRequest.getHeader("User-Agent") : null;
    }
}
