package jakarta.ecofarm_backend.modules.blockchain.facade.impl;

import jakarta.ecofarm_backend.common.dto.response.PageResponse;
import jakarta.ecofarm_backend.common.dto.response.PrivateChainStatus;
import jakarta.ecofarm_backend.common.dto.response.ProofBundle;
import jakarta.ecofarm_backend.common.dto.response.ProofEvent;
import jakarta.ecofarm_backend.common.dto.response.ProofLeaf;
import jakarta.ecofarm_backend.common.dto.response.PublicChainStatus;
import jakarta.ecofarm_backend.common.util.CurrentUserUtil;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Recall;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.security.UserSecurityDetailsPrincipal;
import jakarta.ecofarm_backend.infrastructure.service.AnchorStatusView;
import jakarta.ecofarm_backend.infrastructure.service.BlockchainService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxProcessView;
import jakarta.ecofarm_backend.infrastructure.service.PolygonConfirmationsView;
import jakarta.ecofarm_backend.infrastructure.service.PolygonStatusView;
import jakarta.ecofarm_backend.infrastructure.service.ProofBundleView;
import jakarta.ecofarm_backend.infrastructure.service.ProofVerificationRequest;
import jakarta.ecofarm_backend.infrastructure.service.ProofVerificationView;
import jakarta.ecofarm_backend.infrastructure.service.RecallCommand;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationPageView;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationView;
import jakarta.ecofarm_backend.infrastructure.service.TransactionDetailView;
import jakarta.ecofarm_backend.infrastructure.service.UserService;
import jakarta.ecofarm_backend.modules.blockchain.dto.AnchorStatusResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.DailyAnchorRunResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.OutboxProcessResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.PolygonConfirmationsResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.PolygonStatusResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.ReconciliationItem;
import jakarta.ecofarm_backend.modules.blockchain.dto.ReconciliationPageResponse;
import jakarta.ecofarm_backend.modules.blockchain.dto.TransactionDetailResponse;
import jakarta.ecofarm_backend.modules.blockchain.facade.BlockchainFacade;
import jakarta.ecofarm_backend.modules.verification.dto.EventData;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.List;

@ApplicationScoped
public class BlockchainFacadeImpl implements BlockchainFacade {

    @Inject
    private BlockchainService blockchainService;

    @Inject
    private CurrentUserUtil currentUserUtil;

    @Inject
    private UserService userService;

    @Override
    public PageResponse<Anchor> getAllAnchors(int page, int size) {
        List<Anchor> content = blockchainService.getAllAnchors(page, size);
        return new PageResponse<>(content, page, size, blockchainService.countAnchors());
    }

    @Override
    public ReconciliationPageResponse getReconciliation(int page, int size, boolean onlyMismatch) {
        ReconciliationPageView view = blockchainService.getReconciliation(page, size, onlyMismatch);
        return ReconciliationPageResponse.builder()
                .page(view.page())
                .size(view.size())
                .totalElements(view.totalElements())
                .totalPages(view.totalPages())
                .checkedAt(view.checkedAt())
                .content(view.content().stream().map(this::toReconciliationItem).toList())
                .build();
    }

    private ReconciliationItem toReconciliationItem(ReconciliationView view) {
        return ReconciliationItem.builder()
                .batchId(view.batchId())
                .batchCode(view.batchCode())
                .dbRoot(view.dbRoot())
                .privateRoot(view.privateRoot())
                .publicRoot(view.publicRoot())
                .result(view.result())
                .build();
    }

    @Override
    public AnchorStatusResponse getAnchorStatus(Long batchId) {
        AnchorStatusView view = blockchainService.getAnchorStatus(batchId);
        AnchorStatusResponse.AnchorStatusResponseBuilder response = AnchorStatusResponse.builder()
                .batchId(view.batchId())
                .batchStatus(view.batchStatus())
                .attempts(view.attempts())
                .lastError(view.lastError())
                .nextAttemptAt(view.nextAttemptAt());
        if (view.snapshot() != null) {
            response.snapshot(AnchorStatusResponse.SnapshotInfo.builder()
                    .id(view.snapshot().id())
                    .rootHash(view.snapshot().rootHash())
                    .eventCount(view.snapshot().eventCount())
                    .snapshotAt(view.snapshot().snapshotAt())
                    .build());
        }
        if (view.privateChain() != null) {
            response.privateChain(PrivateChainStatus.builder()
                    .finalized(view.privateChain().finalized())
                    .txHash(view.privateChain().txHash())
                    .build());
        }
        if (view.publicChain() != null) {
            AnchorStatusView.PublicChainInfo chain = view.publicChain();
            response.publicChain(PublicChainStatus.builder()
                    .id(chain.id())
                    .snapshotId(chain.snapshotId())
                    .chainName(chain.chainName())
                    .blockchainTxHash(chain.blockchainTxHash())
                    .blockNumber(chain.blockNumber())
                    .confirmations(chain.confirmations())
                    .status(chain.status())
                    .explorerUrl(chain.explorerUrl())
                    .anchoredAt(chain.anchoredAt())
                    .requiredConfirmations(chain.requiredConfirmations())
                    .build());
        }
        return response.build();
    }

    @Override
    @Transactional
    public Anchor retryAnchor(Long anchorId) {
        return blockchainService.retryAnchor(anchorId);
    }

    @Override
    @Transactional
    public Recall recallBatch(Long batchId, RecallCommand command) {
        User user = null;
        try {
            UserSecurityDetailsPrincipal principal = currentUserUtil.get();
            if (principal != null && principal.getId() != null) {
                user = userService.findById(principal.getId()).orElse(null);
            }
        } catch (Exception ignored) {
        }
        if (user == null) {
            user = userService.findById(1L).orElse(null);
        }
        return blockchainService.recallBatch(batchId, command, user);
    }

    @Override
    public ProofBundle getProofBundle(Long batchId) {
        ProofBundleView view = blockchainService.getProofBundle(batchId);
        return ProofBundle.builder()
                .batchCode(view.batchCode())
                .batchIdHash(view.batchIdHash())
                .hashAlgorithm(view.hashAlgorithm())
                .canonicalization(view.canonicalization())
                .salt(view.salt())
                .merkleRoot(view.merkleRoot())
                .leaves(view.leaves().stream().map(this::toProofLeaf).toList())
                .events(view.events().stream().map(this::toProofEvent).toList())
                .anchor(view.anchor())
                .generatedAt(view.generatedAt())
                .build();
    }

    private ProofLeaf toProofLeaf(ProofBundleView.LeafView view) {
        return ProofLeaf.builder()
                .seq(view.seq())
                .eventHash(view.eventHash())
                .leaf(view.leaf())
                .proof(view.proof())
                .build();
    }

    private ProofEvent toProofEvent(ProofBundleView.EventView view) {
        ProofBundleView.EventPayload payload = view.payload();
        EventData data = EventData.builder()
                .seq(payload.seq())
                .eventType(payload.eventType())
                .status(payload.status())
                .recordedAt(payload.recordedAt())
                .eventHash(payload.eventHash())
                .actorRef(payload.actorRef())
                .build();
        return ProofEvent.builder()
                .seq(view.seq())
                .eventType(view.eventType())
                .payload(data)
                .build();
    }

    @Override
    @Transactional
    public OutboxEvent createTestOutbox(String data) {
        return blockchainService.createTestOutbox(data);
    }

    @Override
    public PolygonStatusResponse getPolygonStatus() throws Exception {
        PolygonStatusView view = blockchainService.getPolygonStatus();
        return PolygonStatusResponse.builder()
                .connected(view.connected())
                .chainId(view.chainId())
                .currentBlockNumber(view.currentBlockNumber())
                .error(view.error())
                .build();
    }

    @Override
    public PolygonStatusResponse getBesuStatus() throws Exception {
        PolygonStatusView view = blockchainService.getBesuStatus();
        return PolygonStatusResponse.builder()
                .connected(view.connected())
                .chainId(view.chainId())
                .currentBlockNumber(view.currentBlockNumber())
                .error(view.error())
                .build();
    }

    @Override
    public PolygonConfirmationsResponse getPolygonConfirmations(String txHash) throws Exception {
        PolygonConfirmationsView view = blockchainService.getPolygonConfirmations(txHash);
        return PolygonConfirmationsResponse.builder()
                .txHash(view.txHash())
                .confirmations(view.confirmations())
                .explorerUrl(view.explorerUrl())
                .build();
    }

    @Override
    public TransactionDetailResponse getTransactionDetail(String txHash) throws Exception {
        TransactionDetailView view = blockchainService.getTransactionDetail(txHash);
        return TransactionDetailResponse.builder()
                .txHash(view.txHash())
                .explorerUrl(view.explorerUrl())
                .from(view.from())
                .to(view.to())
                .rawInputHex(view.rawInputHex())
                .decodedPayload(view.decodedPayload())
                .status(view.status())
                .blockNumber(view.blockNumber())
                .gasUsed(view.gasUsed())
                .confirmations(view.confirmations())
                .build();
    }

    @Override
    public OutboxProcessResponse triggerProcessOutbox() {
        OutboxProcessView view = blockchainService.triggerProcessOutbox();
        return OutboxProcessResponse.builder()
                .triggered(view.triggered())
                .elapsedMs(view.elapsedMs())
                .message(view.message())
                .build();
    }

    @Override
    public DailyAnchorRunResponse triggerDailyAnchor() {
        var summary = blockchainService.triggerDailyAnchor();
        return DailyAnchorRunResponse.builder()
                .batchesScanned(summary.batchesScanned())
                .batchesAnchored(summary.batchesAnchored())
                .totalEventsAnchored(summary.totalEventsAnchored())
                .snapshotIds(summary.snapshotIds())
                .errors(summary.errors())
                .build();
    }

    @Override
    @Transactional
    public Anchor anchorToPolygon(Long batchId) {
        return blockchainService.anchorToPolygon(batchId);
    }

    @Override
    public ProofVerificationView verifyProof(ProofVerificationRequest request) {
        return blockchainService.verifyProof(request);
    }
}
