package jakarta.ecofarm_backend.modules.blockchain.facade;

import jakarta.ecofarm_backend.infrastructure.service.ProofVerificationRequest;
import jakarta.ecofarm_backend.infrastructure.service.ProofVerificationView;
import jakarta.ecofarm_backend.common.dto.response.PageResponse;
import jakarta.ecofarm_backend.common.dto.response.ProofBundle;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Recall;
import jakarta.ecofarm_backend.infrastructure.service.RecallCommand;
import jakarta.ecofarm_backend.modules.blockchain.dto.AnchorStatusResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.DailyAnchorRunResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.OutboxProcessResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.PolygonConfirmationsResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.PolygonStatusResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.ReconciliationPageResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.TransactionDetailResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public interface BlockchainFacade {

    PageResponse<Anchor> getAllAnchors(@PositiveOrZero int page, @Positive int size);

    ReconciliationPageResponse getReconciliation(int page, int size, boolean onlyMismatch);

    AnchorStatusResponse getAnchorStatus(@Positive Long batchId);

    Anchor retryAnchor(@Positive Long anchorId);

    Recall recallBatch(@Positive Long batchId, @Valid RecallCommand command);

    ProofBundle getProofBundle(@Positive Long batchId);

    ProofVerificationView verifyProof(@Valid ProofVerificationRequest request);

    OutboxEvent createTestOutbox(String data);

    PolygonStatusResponse getPolygonStatus() throws Exception;

    PolygonStatusResponse getBesuStatus() throws Exception;

    PolygonConfirmationsResponse getPolygonConfirmations(String txHash) throws Exception;

    TransactionDetailResponse getTransactionDetail(String txHash) throws Exception;

    OutboxProcessResponse triggerProcessOutbox();

    DailyAnchorRunResponse triggerDailyAnchor();

    Anchor anchorToPolygon(@Positive Long batchId);
}
