package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Recall;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.List;

public interface BlockchainService {

    List<Anchor> getAllAnchors(@PositiveOrZero int page, @Positive int size);

    long countAnchors();

    ReconciliationPageView getReconciliation(int page, int size, boolean onlyMismatch);

    AnchorStatusView getAnchorStatus(@Positive Long batchId);

    Anchor retryAnchor(@Positive Long anchorId);

    Recall recallBatch(@Positive Long batchId, RecallCommand command, User currentUser);

    ProofBundleView getProofBundle(@Positive Long batchId);

    ProofVerificationView verifyProof(ProofVerificationRequest request);

    OutboxEvent createTestOutbox(String data);

    PolygonStatusView getPolygonStatus() throws Exception;

    PolygonStatusView getBesuStatus() throws Exception;

    PolygonConfirmationsView getPolygonConfirmations(String txHash) throws Exception;

    TransactionDetailView getTransactionDetail(String txHash) throws Exception;

    OutboxProcessView triggerProcessOutbox();

    DailyAnchorSummaryView triggerDailyAnchor();

    Anchor anchorToPolygon(@Positive Long batchId);
}
