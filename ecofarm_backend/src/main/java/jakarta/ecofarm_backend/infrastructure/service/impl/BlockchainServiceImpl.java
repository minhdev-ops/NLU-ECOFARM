package jakarta.ecofarm_backend.infrastructure.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.dto.response.AnchorResponse;
import jakarta.ecofarm_backend.common.enums.AnchorEvent;
import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.common.enums.BatchEvent;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.util.BlockchainChainUtil;
import jakarta.ecofarm_backend.common.util.BlockchainPayloadUtil;
import jakarta.ecofarm_backend.common.util.CanonicalJsonUtil;
import jakarta.ecofarm_backend.common.util.MerkleHashUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.BlockchainClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.PolygonClient;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Recall;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.User;
import jakarta.ecofarm_backend.infrastructure.service.AnchorService;
import jakarta.ecofarm_backend.infrastructure.service.AnchorStatusView;
import jakarta.ecofarm_backend.infrastructure.service.BatchService;
import jakarta.ecofarm_backend.infrastructure.service.BlockchainAnchoringService;
import jakarta.ecofarm_backend.infrastructure.service.BlockchainService;
import jakarta.ecofarm_backend.infrastructure.service.CultivationEventService;
import jakarta.ecofarm_backend.infrastructure.service.DailyAnchorSummaryView;
import jakarta.ecofarm_backend.infrastructure.service.MerkleBatchingService;
import jakarta.ecofarm_backend.infrastructure.service.MerkleSnapshotService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxProcessView;
import jakarta.ecofarm_backend.infrastructure.service.PolygonConfirmationsView;
import jakarta.ecofarm_backend.infrastructure.service.PolygonStatusView;
import jakarta.ecofarm_backend.infrastructure.service.ProofBundleView;
import jakarta.ecofarm_backend.infrastructure.service.ProofVerificationRequest;
import jakarta.ecofarm_backend.infrastructure.service.ProofVerificationView;
import jakarta.ecofarm_backend.infrastructure.service.RecallCommand;
import jakarta.ecofarm_backend.infrastructure.service.RecallService;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationPageView;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationService;
import jakarta.ecofarm_backend.infrastructure.service.ReconciliationView;
import jakarta.ecofarm_backend.infrastructure.service.TransactionDetailView;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.datatypes.Function;
import org.web3j.abi.datatypes.generated.Bytes32;
import org.web3j.crypto.Hash;
import org.web3j.utils.Numeric;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class BlockchainServiceImpl implements BlockchainService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger log = LogManager.getLogger(BlockchainServiceImpl.class);

    @Inject
    private AnchorService anchorService;

    @Inject
    private OutboxEventService outboxEventService;

    @Inject
    private MerkleSnapshotService snapshotService;

    @Inject
    private BatchService batchService;

    @Inject
    private RecallService recallService;

    @Inject
    private ReconciliationService reconciliationService;

    @Inject
    private BlockchainAnchoringService anchoringService;

    @Inject
    private PolygonClient polygonClient;

    @Inject
    private BesuClient besuClient;

    @Inject
    private BlockchainConfig config;

    @Inject
    private CultivationEventService cultivationEventService;

    @Inject
    private MerkleBatchingService merkleBatchingService;

    @Inject
    private DailyAnchorJob dailyAnchorJob;

    @Override
    public List<Anchor> getAllAnchors(int page, int size) {
        return anchorService.findPage(page, size);
    }

    @Override
    public long countAnchors() {
        return anchorService.count();
    }

    @Override
    public ReconciliationPageView getReconciliation(int page, int size, boolean onlyMismatch) {
        List<ReconciliationView> items = reconciliationService.reconcileAll();
        if (onlyMismatch) {
            items = items.stream()
                    .filter(item -> !"OK".equals(item.result()))
                    .toList();
        }
        int total = items.size();
        int from = Math.min(page * size, total);
        int to = Math.min(from + size, total);
        return new ReconciliationPageView(
                page, size, total,
                size > 0 ? (int) Math.ceil((double) total / size) : 0,
                System.currentTimeMillis(),
                items.subList(from, to)
        );
    }

    @Override
    public AnchorStatusView getAnchorStatus(Long batchId) {
        Optional<MerkleSnapshot> snapshotOpt = Optional.ofNullable(snapshotService.findByBatchId(batchId));

        Batch batch = batchService.findById(batchId);
        BatchStatus actualBatchStatus = batch != null ? batch.getStatus() : null;

        if (snapshotOpt.isEmpty()) {
            return new AnchorStatusView(
                    batchId,
                    actualBatchStatus != null ? actualBatchStatus.name() : BatchStatus.DRAFT.name(),
                    null,
                    new AnchorStatusView.PrivateChainInfo(false, null),
                    new AnchorStatusView.PublicChainInfo(
                            null, null, null, null, null, 0,
                            AnchorStatus.PENDING.name(), null, null,
                            config.getRequiredConfirmations()),
                    0, null, null
            );
        }

        MerkleSnapshot snapshot = snapshotOpt.get();
        AnchorStatusView.SnapshotInfo snapshotInfo = new AnchorStatusView.SnapshotInfo(
                snapshot.getId(), snapshot.getRootHash(), snapshot.getEventCount(), snapshot.getSnapshotAt());

        List<Anchor> anchors = anchorService.findBySnapshotId(snapshot.getId());
        Anchor privateAnchor = latestAnchor(anchors, false);
        Anchor publicAnchor = latestAnchor(anchors, true);

        if (privateAnchor == null && publicAnchor == null) {
            return new AnchorStatusView(
                    batchId,
                    actualBatchStatus != null ? actualBatchStatus.name() : BatchStatus.ANCHORING.name(),
                    snapshotInfo,
                    new AnchorStatusView.PrivateChainInfo(false, null),
                    new AnchorStatusView.PublicChainInfo(
                            null, null, null, null, null, 0,
                            AnchorStatus.PENDING.name(), null, null,
                            config.getRequiredConfirmations()),
                    0, null, null
            );
        }

        AnchorStatus publicStatus = publicAnchor != null ? publicAnchor.getStatus() : null;
        AnchorStatus privateStatus = privateAnchor != null ? privateAnchor.getStatus() : null;
        BatchStatus derivedStatus = (publicStatus != null ? publicStatus : privateStatus).toBatchStatus();

        AnchorStatusView.PrivateChainInfo privateChain = new AnchorStatusView.PrivateChainInfo(
                AnchorStatus.CONFIRMED == privateStatus,
                privateAnchor != null ? privateAnchor.getBlockchainTxHash() : null
        );

        AnchorStatusView.PublicChainInfo publicChain;
        if (publicAnchor != null) {
            publicChain = toPublicChainInfo(publicAnchor, publicStatus != null ? publicStatus.name() : AnchorStatus.PENDING.name());
        } else {
            publicChain = new AnchorStatusView.PublicChainInfo(
                    null, null, null, null, null, 0,
                    AnchorStatus.PENDING.name(), null, null,
                    config.getRequiredConfirmations()
            );
        }

        return new AnchorStatusView(
                batchId,
                actualBatchStatus != null ? actualBatchStatus.name() : derivedStatus.name(),
                snapshotInfo,
                privateChain,
                publicChain,
                anchors.size(),
                null,
                null
        );
    }

    private AnchorStatusView.PublicChainInfo toPublicChainInfo(Anchor anchor, String statusStr) {
        String txHash = anchor.getBlockchainTxHash();
        int confirmations = AnchorStatus.CONFIRMED == anchor.getStatus()
                ? config.getRequiredConfirmations() : 0;
        return new AnchorStatusView.PublicChainInfo(
                anchor.getId(),
                anchor.getSnapshot() != null ? anchor.getSnapshot().getId() : null,
                anchor.getChainName(),
                txHash,
                anchor.getBlockNumber(),
                confirmations,
                statusStr,
                txHash != null ? config.publicTxUrl(txHash) : null,
                anchor.getAnchoredAt(),
                config.getRequiredConfirmations()
        );
    }

    private Anchor latestAnchor(List<Anchor> anchors, boolean publicChain) {
        return anchors.stream()
                .filter(a -> publicChain
                        ? BlockchainChainUtil.isPublicChainName(a.getChainName(), config)
                        : BlockchainChainUtil.isPrivateChainName(a.getChainName(), config))
                .max(Comparator.comparing(a -> a.getId() != null ? a.getId() : Long.MIN_VALUE))
                .orElse(null);
    }

    @Override
    @Transactional
    public Anchor retryAnchor(Long anchorId) {
        Anchor anchor = Optional.ofNullable(anchorService.findById(anchorId))
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.ANCHOR_NOT_FOUND));

        if (anchor.getStatus() == null || !anchor.canFire(AnchorEvent.RETRY)) {
            throw new ConflictException(ErrorCode.ANCHOR_NOT_RETRYABLE);
        }

        MerkleSnapshot snapshot = anchor.getSnapshot();
        Batch batch = snapshot != null ? snapshot.getBatch() : null;
        if (snapshot == null || batch == null) {
            throw new ConflictException(ErrorCode.ANCHOR_NOT_RETRYABLE,
                    List.of("Anchor không gắn với Merkle snapshot nào nên không thể neo lại"));
        }

        anchor.applyStatus(anchor.fire(AnchorEvent.RETRY));
        anchor.setAnchoredAt(null);
        anchorService.persist(anchor);
        if (batch.getStatus() == BatchStatus.ANCHOR_FAILED && batchService != null) {
            batch.applyStatus(BatchStatus.ANCHORING);
            batchService.save(batch);
        }

        String batchKey = batch.getBatchCode() != null ? batch.getBatchCode() : String.valueOf(batch.getId());
        String batchIdHash = Hash.sha3String(batchKey);
        OutboxTarget target = BlockchainChainUtil.isPublicChainName(anchor.getChainName(), config)
                ? OutboxTarget.PUBLIC : OutboxTarget.PRIVATE;
        boolean updatePublic = target == OutboxTarget.PUBLIC && anchorService.findBySnapshotId(snapshot.getId()).stream()
                .anyMatch(a -> !java.util.Objects.equals(a.getId(), anchor.getId())
                        && BlockchainChainUtil.isPublicChainName(a.getChainName(), config)
                        && (a.getStatus() == AnchorStatus.SUBMITTED || a.getStatus() == AnchorStatus.CONFIRMED));
        Map<String, Object> payload = buildAnchorOutboxPayload(batch, batchIdHash, snapshot, updatePublic);
        try {
            outboxEventService.persist(OutboxEvent.builder()
                    .batchIdHash(batchIdHash)
                    .seq(outboxEventService.findNextSeqByBatchIdHash(batchIdHash))
                    .targetChain(target)
                    .payload(JSON.writeValueAsString(payload))
                    .status(OutboxEvent.OutboxStatus.PENDING)
                    .retryCount(0)
                    .build());
        } catch (Exception e) {
            throw new IllegalStateException("Không xếp lại được hàng đợi neo cho anchor " + anchorId, e);
        }

        return anchor;
    }

    @Override
    @Transactional
    public Recall recallBatch(Long batchId, RecallCommand command, User currentUser) {
        Batch batch = Optional.ofNullable(batchService.findById(batchId))
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND));

        BatchStatus current = batch.getStatus() != null ? batch.getStatus() : BatchStatus.DRAFT;
        if (!current.canFire(BatchEvent.RECALL)) {
            throw new ConflictException(ErrorCode.BATCH_NOT_RECALLABLE,
                    List.of("Lô đang ở trạng thái " + current.name()));
        }
        batch.applyStatus(current.fire(BatchEvent.RECALL));
        batchService.save(batch);

        Recall recall = Recall.builder()
                .batch(batch)
                .createdByUser(currentUser)
                .recallReason(command.recallReason())
                .initiatedAt(System.currentTimeMillis())
                .affectedQuantity(command.affectedQuantity())
                .notes(command.notes())
                .build();
        recallService.persist(recall);
        return recall;
    }

    @Override
    public ProofBundleView getProofBundle(Long batchId) {
        Batch batch = batchService.findById(batchId);
        String batchKey = batch != null && batch.getBatchCode() != null ? batch.getBatchCode() : String.valueOf(batchId);

        MerkleSnapshot snapshot = snapshotService.findByBatchId(batchId);
        String rootHash = snapshot != null ? snapshot.getRootHash() : null;

        List<ProofBundleView.LeafView> leaves = new ArrayList<>();
        List<ProofBundleView.EventView> events = new ArrayList<>();
        AnchorResponse anchorResponse = null;
        if (snapshot != null) {
            List<CultivationEvent> rawEvents = cultivationEventService.findByBatchIdOrderBySeqAsc(batchId);
            List<CultivationEvent> cultivateEvents = rawEvents == null ? List.of() : rawEvents.stream()
                    .filter(e -> e.getStatus() != EventChainStatus.SUPERSEDED
                            && e.getReviewStatus() != EventReviewStatus.REJECTED)
                    .toList();
            if (!cultivateEvents.isEmpty()) {
                try {
                    MerkleBatchingService.BatchResult batchResult = merkleBatchingService.buildBatch(cultivateEvents, batchKey);
                    List<String> leafHashes = batchResult.leafHashes();
                    for (int i = 0; i < leafHashes.size(); i++) {
                        CultivationEvent ev = i < cultivateEvents.size() ? cultivateEvents.get(i) : null;
                        List<String> proof = batchResult.proofs().get(i);
                        leaves.add(new ProofBundleView.LeafView(
                                ev != null && ev.getSeq() != null ? ev.getSeq() : i + 1,
                                ev != null ? CanonicalJsonUtil.hashJson(ev.getEventData()) : null,
                                leafHashes.get(i),
                                proof
                        ));
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
            for (CultivationEvent ev : cultivateEvents) {
                String eventTypeName = ev.getEventType() != null ? ev.getEventType().name() : null;
                String eventStatus = ev.getStatus() != null ? ev.getStatus().name() : null;
                ProofBundleView.EventPayload payload = new ProofBundleView.EventPayload(
                        ev.getSeq(), eventTypeName, eventStatus,
                        ev.getRecordedAt() != null ? ev.getRecordedAt() : ev.getCreatedAt(),
                        CanonicalJsonUtil.hashJson(ev.getEventData()),
                        ev.getRecordedBy() != null ? "usr_" + ev.getRecordedBy().getId() : null
                );
                events.add(new ProofBundleView.EventView(ev.getSeq(), eventTypeName, payload));
            }

            List<Anchor> anchors = anchorService.findBySnapshotId(snapshot.getId());
            if (anchors != null && !anchors.isEmpty()) {
                Anchor best = anchors.stream()
                        .max(Comparator.comparingInt((Anchor a) -> BlockchainChainUtil.isPublicChainName(a.getChainName(), config) ? 100 : 0)
                                .thenComparing(a -> AnchorStatus.CONFIRMED.equals(a.getStatus()) ? 50 : 0)
                                .thenComparing(a -> a.getId() != null ? a.getId() : Long.MIN_VALUE))
                        .orElse(null);
                if (best != null) {
                    boolean isPublic = BlockchainChainUtil.isPublicChainName(best.getChainName(), config);
                    String explorerUrl = best.getBlockchainTxHash() == null ? null
                            : (isPublic ? config.publicTxUrl(best.getBlockchainTxHash()) : config.privateTxUrl(best.getBlockchainTxHash()));
                    anchorResponse = AnchorResponse.builder()
                            .id(best.getId())
                            .snapshotId(best.getSnapshot() != null ? best.getSnapshot().getId() : null)
                            .chainName(best.getChainName())
                            .blockchainTxHash(best.getBlockchainTxHash())
                            .blockNumber(best.getBlockNumber())
                            .status(best.getStatus() != null ? best.getStatus().name() : null)
                            .anchoredAt(best.getAnchoredAt())
                            .explorerUrl(explorerUrl)
                            .build();
                }
            }
        }
        return new ProofBundleView(
                batch != null && batch.getBatchCode() != null ? batch.getBatchCode() : "BATCH-" + batchId,
                Hash.sha3String(batchKey),
                "keccak256",
                "RFC8785",
                batchKey,
                rootHash,
                leaves,
                events,
                anchorResponse,
                System.currentTimeMillis()
        );
    }

    @Override
    public OutboxEvent createTestOutbox(String data) {
        return outboxEventService.createTestOutbox(data);
    }

    @Override
    public PolygonStatusView getPolygonStatus() {
        long chainId = config.getPublicChainId();
        boolean connected = false;
        Long currentBlockNumber = null;
        String error = null;
        try {
            polygonClient.connect();
            connected = polygonClient.isConnected();
            currentBlockNumber = polygonClient.getCurrentBlockNumber();
        } catch (Exception e) {
            error = e.getMessage();
        }
        return new PolygonStatusView(connected, chainId, currentBlockNumber, error);
    }

    @Override
    public PolygonStatusView getBesuStatus() {
        long chainId = 1337L;
        try {
            chainId = Long.parseLong(config.getPrivateNetworkId());
        } catch (Exception ignored) {
        }
        boolean connected = false;
        Long currentBlockNumber = null;
        String error = null;
        try {
            besuClient.connect();
            connected = besuClient.isConnected();
            currentBlockNumber = besuClient.getCurrentBlockNumber();
        } catch (Exception e) {
            error = e.getMessage();
        }
        return new PolygonStatusView(connected, chainId, currentBlockNumber, error);
    }

    @Override
    public PolygonConfirmationsView getPolygonConfirmations(String txHash) throws Exception {
        int confirmations = polygonClient.getConfirmations(txHash);
        return new PolygonConfirmationsView(txHash, confirmations, config.publicTxUrl(txHash));
    }

    @Override
    public TransactionDetailView getTransactionDetail(String txHash) throws Exception {
        Map<String, Object> info = polygonClient.getTransactionInfo(txHash);
        return new TransactionDetailView(
                (String) info.get("txHash"),
                (String) info.get("explorerUrl"),
                (String) info.get("from"),
                (String) info.get("to"),
                (String) info.get("rawInputHex"),
                (String) info.get("decodedPayload"),
                (String) info.get("status"),
                (Long) info.get("blockNumber"),
                (Long) info.get("gasUsed"),
                (Long) info.get("confirmations")
        );
    }

    @Override
    public OutboxProcessView triggerProcessOutbox() {
        long before = System.currentTimeMillis();
        int requeued = outboxEventService != null ? outboxEventService.requeueFailed() : 0;
        anchoringService.processOutbox();
        long elapsed = System.currentTimeMillis() - before;
        String msg = requeued > 0
                ? "Đã đưa " + requeued + " bản ghi lỗi vào hàng đợi và xử lý Outbox"
                : "processOutbox() executed manually";
        return new OutboxProcessView(true, elapsed, msg);
    }

    @Override
    public DailyAnchorSummaryView triggerDailyAnchor() {
        if (dailyAnchorJob == null) {
            return new DailyAnchorSummaryView(0, 0, 0, List.of(), List.of("DailyAnchorJob unavailable"));
        }
        return dailyAnchorJob.runDailyAnchor();
    }

    @Override
    @Transactional
    public Anchor anchorToPolygon(Long batchId) {
        MerkleSnapshot snapshot = Optional.ofNullable(snapshotService.findByBatchId(batchId))
                .orElseThrow(() -> new EntityNotFoundException(ErrorCode.ANCHOR_NOT_FOUND));
        Batch batch = snapshot.getBatch() != null ? snapshot.getBatch() : batchService.findById(batchId);
        String batchKey = (batch != null && batch.getBatchCode() != null) ? batch.getBatchCode() : String.valueOf(batchId);
        String batchIdHash = Hash.sha3String(batchKey);
        boolean update = anchorService.findBySnapshotId(snapshot.getId()).stream()
                .anyMatch(a -> BlockchainChainUtil.isPublicChainName(a.getChainName(), config)
                        && (a.getStatus() == AnchorStatus.SUBMITTED || a.getStatus() == AnchorStatus.CONFIRMED));

        Anchor anchor = Anchor.builder()
                .snapshot(snapshot)
                .chainName(BlockchainChainUtil.publicChainName(config))
                .status(AnchorStatus.PENDING)
                .build();
        anchorService.persist(anchor);
        try {
            String polygonPayload = JSON.writeValueAsString(buildAnchorOutboxPayload(batch, batchIdHash, snapshot, update));
            String txHash = polygonClient.sendTransaction(polygonPayload);
            anchor.applyStatus(anchor.fire(AnchorEvent.SUBMIT));
            anchor.setBlockchainTxHash(txHash);
            anchor.setBlockNumber(polygonClient.getCurrentBlockNumber());
            anchor.setAnchoredAt(System.currentTimeMillis());
            anchorService.merge(anchor);
        } catch (Exception e) {
            if (anchor.canFire(AnchorEvent.FAIL)) {
                anchor.applyStatus(anchor.fire(AnchorEvent.FAIL));
            }
            anchorService.merge(anchor);
            throw new RuntimeException("Không thể neo lên Polygon: " + e.getMessage(), e);
        }
        return anchor;
    }

    @Override
    public ProofVerificationView verifyProof(ProofVerificationRequest request) {
        if (request == null || request.getLeaf() == null || request.getProof() == null || request.getExpectedRoot() == null) {
            return ProofVerificationView.builder()
                    .valid(false)
                    .message("Invalid request: leaf, proof, and expectedRoot are required")
                    .build();
        }

        String computedRoot = verifyMerkleProof(request.getLeaf(), request.getProof());
        boolean valid = computedRoot != null && computedRoot.equalsIgnoreCase(request.getExpectedRoot());

        ProofVerificationView.ProofVerificationViewBuilder builder = ProofVerificationView.builder()
                .valid(valid)
                .computedRoot(computedRoot)
                .expectedRoot(request.getExpectedRoot())
                .message(valid ? "Proof is valid" : "Proof verification failed: computed root does not match expected root");

        if (request.getContractAddress() != null && !request.getContractAddress().isBlank()
                && request.getChainId() != null) {
            String onChainRoot = null;
            try {
                BlockchainClient client = getClientForChain(request.getChainId());
                if (client != null) {
                    String batchIdHash = resolveRequestBatchIdHash(request);
                    onChainRoot = queryContractRoot(client, request.getContractAddress(), batchIdHash);
                }
            } catch (Exception e) {
                log.warn("Failed to query on-chain root: {}", e.getMessage());
            }
            if (onChainRoot != null) {
                boolean onChainMatch = onChainRoot.equalsIgnoreCase(computedRoot);
                builder.onChainRoot(onChainRoot)
                        .onChainMatch(onChainMatch)
                        .message(valid
                                ? (onChainMatch ? "Proof valid and matches on-chain root" : "Proof valid but does not match on-chain root")
                                : "Proof invalid; on-chain root available for manual verification");
            }
        }

        return builder.build();
    }

    private String resolveRequestBatchIdHash(ProofVerificationRequest request) {
        if (request.getBatchIdHash() != null && !request.getBatchIdHash().isBlank()) {
            String normalized = BlockchainPayloadUtil.normalizeRoot(request.getBatchIdHash());
            if (normalized != null) {
                return normalized;
            }
        }
        if (request.getBatchCode() != null && !request.getBatchCode().isBlank()) {
            return Hash.sha3String(request.getBatchCode().trim());
        }
        return MerkleHashUtil.ZERO_HASH;
    }

    private Map<String, Object> buildAnchorOutboxPayload(Batch batch, String batchIdHash, MerkleSnapshot snapshot, boolean update) {
        int eventCount = snapshot.getEventCount() != null ? snapshot.getEventCount() : 1;
        int fromSeq = 1;
        int toSeq = Math.max(1, eventCount);
        if (snapshot.getMetadata() != null && !snapshot.getMetadata().isBlank()) {
            try {
                JsonNode meta = JSON.readTree(snapshot.getMetadata());
                if (meta.hasNonNull("fromSeq")) fromSeq = meta.get("fromSeq").asInt();
                if (meta.hasNonNull("toSeq")) toSeq = meta.get("toSeq").asInt();
            } catch (Exception ignored) {
            }
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", "FINALIZE_BATCH");
        payload.put("batchId", batchIdHash);
        if (batch != null) {
            payload.put("batchNumericId", batch.getId());
            payload.put("batchCode", batch.getBatchCode());
        }
        payload.put("snapshotId", snapshot.getId());
        payload.put("root", snapshot.getRootHash());
        payload.put("rootHash", snapshot.getRootHash());
        payload.put("merkleRoot", snapshot.getRootHash());
        payload.put("eventHash", snapshot.getRootHash());
        payload.put("prevHash", resolvePrevHashForBatch(batch));
        payload.put("fromSeq", fromSeq);
        payload.put("toSeq", toSeq);
        payload.put("count", eventCount);
        payload.put("eventCount", eventCount);
        payload.put("update", update);
        return payload;
    }

    private String resolvePrevHashForBatch(Batch batch) {
        if (batch == null || batch.getId() == null || cultivationEventService == null) {
            return MerkleHashUtil.ZERO_HASH;
        }
        try {
            return cultivationEventService.findTopByBatchIdOrderBySeqDesc(batch.getId())
                    .map(CultivationEvent::getEventData)
                    .map(CanonicalJsonUtil::hashJson)
                    .orElse(MerkleHashUtil.ZERO_HASH);
        } catch (Exception e) {
            return MerkleHashUtil.ZERO_HASH;
        }
    }

    private BlockchainClient getClientForChain(Integer chainId) {
        if (BlockchainChainUtil.isPublicChain(chainId, config)) {
            return polygonClient;
        }
        if (BlockchainChainUtil.isPrivateChain(chainId, config)) {
            return besuClient;
        }
        return null;
    }

    private String queryContractRoot(BlockchainClient client, String contractAddress, String batchIdHash) throws Exception {
        try {
            String raw = client.callContract(contractAddress, buildCalldata("getRoot", batchIdHash));
            if (raw != null && raw.length() >= 66) {
                String rootWord = raw.substring(0, 66);
                String normalized = BlockchainPayloadUtil.normalizeRoot(rootWord);
                if (normalized != null) {
                    return normalized;
                }
            }
        } catch (Exception ignored) {
        }
        String fallback = client.callContract(contractAddress, buildCalldata("getMerkleRoot", batchIdHash));
        return BlockchainPayloadUtil.normalizeRoot(fallback);
    }

    private String buildCalldata(String functionName, String batchIdHash) {
        Function function = new Function(functionName,
                Collections.singletonList(new Bytes32(Numeric.hexStringToByteArray(batchIdHash))),
                Collections.emptyList());
        return FunctionEncoder.encode(function);
    }

    private String verifyMerkleProof(String leaf, List<String> proof) {
        return MerkleHashUtil.verifyProof(leaf, proof);
    }
}
