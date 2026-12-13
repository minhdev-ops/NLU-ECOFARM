package jakarta.ecofarm_backend.modules.blockchain;

import jakarta.ecofarm_backend.infrastructure.service.ProofVerificationRequest;
import jakarta.ecofarm_backend.infrastructure.service.ProofVerificationView;
import jakarta.ecofarm_backend.common.annotation.RequireRoles;
import jakarta.ecofarm_backend.common.dto.response.PageResponse;
import jakarta.ecofarm_backend.common.dto.response.ProofBundle;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.service.RecallCommand;
import jakarta.ecofarm_backend.modules.blockchain.dto.AnchorStatusResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.DailyAnchorRunResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.OutboxProcessResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.PolygonConfirmationsResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.PolygonStatusResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.ReconciliationPageResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.TransactionDetailResponse;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Recall;
import jakarta.ecofarm_backend.modules.blockchain.facade.BlockchainFacade;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import java.util.List;

@Path("/v1/block-chain")
@Tag(name = "Blockchain", description = "Quản lý neo Blockchain, sổ cái và đối soát")
@RequireRoles(value = {"ADMIN", "ENGINEER"})
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class BlockchainResource {

    private static final String TX_HASH_PATTERN = "^0x[0-9a-fA-F]{64}$";

    @Inject
    private BlockchainFacade blockchainFacade;

    @GET
    @Path("/admin/anchors")
    @Operation(summary = "Lấy danh sách anchor theo phân trang", description = "Danh sách bản ghi neo sổ cái on-chain và private chain có phân trang")
    public PageResponse<Anchor> getAllAnchors(
            @QueryParam("page") @DefaultValue("0") @PositiveOrZero int page,
            @QueryParam("size") @DefaultValue("20") @Positive int size
    ) {
        return this.blockchainFacade.getAllAnchors(page, size);
    }

    @GET
    @Path("/admin/reconciliation")
    @Operation(summary = "Đối soát dữ liệu", description = "Đối soát Merkle root giữa cơ sở dữ liệu và on-chain")
    public ReconciliationPageResponse getReconciliation(
            @QueryParam("page") @DefaultValue("0") @PositiveOrZero int page,
            @QueryParam("size") @DefaultValue("20") @Positive int size,
            @QueryParam("onlyMismatch") boolean onlyMismatch
    ) {
        return this.blockchainFacade.getReconciliation(page, size, onlyMismatch);
    }

    @GET
    @Path("/batches/{batchId}/anchor-status")
    @RequireRoles({"PACKER", "ENGINEER", "ADMIN"})
    @Operation(summary = "Trạng thái neo của lô hàng", description = "Kiểm tra tiến độ neo on-chain, số lượt thử và txHash")
    public AnchorStatusResponse getAnchorStatus(@PathParam("batchId") @Positive Long batchId) {
        return this.blockchainFacade.getAnchorStatus(batchId);
    }

    @POST
    @Path("/admin/anchors/{anchorId}/retry")
    @Operation(summary = "Thử lại neo", description = "Đưa anchor FAILED về PENDING để thử lại")
    public Anchor retryAnchor(@PathParam("anchorId") @Positive Long anchorId) {
        return this.blockchainFacade.retryAnchor(anchorId);
    }

    @POST
    @Path("/batches/{batchId}/recall")
    @RequireRoles(value = {"ADMIN"})
    @Operation(summary = "Thu hồi lô hàng", description = "Ghi nhận sự kiện thu hồi lô hàng khẩn cấp")
    public Recall recallBatch(@PathParam("batchId") @Positive Long batchId, @Valid RecallCommand req) {
        return this.blockchainFacade.recallBatch(batchId, req);
    }

    @GET
    @Path("/batches/{batchId}/proof-bundle")
    @RequireRoles({"PACKER", "ENGINEER", "ADMIN"})
    @Operation(summary = "Lấy gói chứng minh Merkle", description = "Cung cấp leaf, salt và Merkle proof cho lô hàng")
    public ProofBundle getProofBundle(@PathParam("batchId") @Positive Long batchId) {
        return this.blockchainFacade.getProofBundle(batchId);
    }

    @POST
    @Path("/admin/outbox/test")
    @Operation(summary = "Tạo outbox test", description = "Tạo một bản ghi outbox mẫu để kiểm tra anchoring worker")
    public OutboxEvent createTestOutbox(@QueryParam("data") @DefaultValue("EcoFarm Polygon Test") String data) {
        return this.blockchainFacade.createTestOutbox(data);
    }

    @POST
    @Path("/admin/outbox/process")
    @Operation(summary = "Kích hoạt xử lý outbox thủ công", description = "Chạy tiến trình neo ngay lập tức")
    public OutboxProcessResponse triggerProcessOutbox() {
        return this.blockchainFacade.triggerProcessOutbox();
    }

    @POST
    @Path("/verify-proof")
    @RequireRoles({"ADMIN", "ENGINEER", "PACKER"})
    @Operation(summary = "Xác thực Merkle proof", description = "Xác thực một Merkle proof so với root kỳ vọng, có thể kiểm tra thêm trên on-chain")
    public ProofVerificationView verifyProof(@Valid ProofVerificationRequest request) {
        return this.blockchainFacade.verifyProof(request);
    }

    @GET
    @Path("/admin/polygon/status")
    @Operation(summary = "Trạng thái kết nối Polygon", description = "Kiểm tra kết nối RPC Polygon Amoy và block number hiện tại")
    public PolygonStatusResponse testPolygonStatus() throws Exception {
        return this.blockchainFacade.getPolygonStatus();
    }

    @GET
    @Path("/admin/besu/status")
    @Operation(summary = "Trạng thái kết nối Besu Private", description = "Kiểm tra kết nối RPC Besu Private và block number hiện tại")
    public PolygonStatusResponse testBesuStatus() throws Exception {
        return this.blockchainFacade.getBesuStatus();
    }

    @POST
    @Path("/admin/daily-anchor/run")
    @Operation(summary = "Gom Merkle và xếp hàng neo Polygon", description = "Chạy thủ công tiến trình gom các sự kiện chưa neo thành Merkle root và tạo outbox neo lên Polygon")
    public DailyAnchorRunResponse triggerDailyAnchor() {
        return this.blockchainFacade.triggerDailyAnchor();
    }

    @POST
    @Path("/admin/batches/{batchId}/anchor-polygon")
    @Operation(summary = "Neo lô lên Polygon", description = "Neo trực tiếp MerkleSnapshot hiện tại của lô lên Polygon Amoy")
    public Anchor anchorToPolygon(@PathParam("batchId") @Positive Long batchId) {
        return this.blockchainFacade.anchorToPolygon(batchId);
    }

    @GET
    @Path("/admin/polygon/confirmations/{txHash}")
    @Operation(summary = "Kiểm tra số confirmations", description = "Tra cứu số lượng xác nhận khối cho giao dịch")
    public PolygonConfirmationsResponse testPolygonConfirmations(@PathParam("txHash") @Pattern(regexp = TX_HASH_PATTERN, message = "txHash phải có dạng 0x + 64 ký tự hex") String txHash) throws Exception {
        return this.blockchainFacade.getPolygonConfirmations(txHash);
    }

    @GET
    @Path("/admin/transactions/{txHash}")
    @Operation(summary = "Chi tiết giao dịch", description = "Lấy thông tin biên lai và log giao dịch từ Polygon")
    public TransactionDetailResponse getTransactionDetail(@PathParam("txHash") @Pattern(regexp = TX_HASH_PATTERN, message = "txHash phải có dạng 0x + 64 ký tự hex") String txHash) throws Exception {
        return this.blockchainFacade.getTransactionDetail(txHash);
    }
}
