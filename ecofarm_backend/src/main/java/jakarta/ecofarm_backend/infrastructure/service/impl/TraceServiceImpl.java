package jakarta.ecofarm_backend.infrastructure.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.dto.response.AnchorResponse;
import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.VerifyResultStatus;
import jakarta.ecofarm_backend.common.util.BlockchainChainUtil;
import jakarta.ecofarm_backend.common.util.BlockchainPayloadUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.blockchain.BesuClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.BlockchainClient;
import jakarta.ecofarm_backend.infrastructure.blockchain.PolygonClient;
import jakarta.ecofarm_backend.infrastructure.cache.AnchorRootCache;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.TraceData;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.VerTraceRepository;
import jakarta.ecofarm_backend.infrastructure.service.MerkleBatchingService;
import jakarta.ecofarm_backend.infrastructure.service.MerkleTreeService;
import jakarta.ecofarm_backend.infrastructure.service.ProofBundleView;
import jakarta.ecofarm_backend.infrastructure.service.QrCodeService;
import jakarta.ecofarm_backend.infrastructure.service.QrScanLogService;
import jakarta.ecofarm_backend.infrastructure.service.TraceService;
import jakarta.ecofarm_backend.infrastructure.service.TraceView;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.web3j.crypto.Hash;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@ApplicationScoped
public class TraceServiceImpl implements TraceService {

    private static final Logger log = LogManager.getLogger(TraceServiceImpl.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Inject
    private PolygonClient polygonClient;

    @Inject
    private BesuClient besuClient;

    @Inject
    private BlockchainConfig blockchainConfig;

    @Inject
    private MerkleBatchingService merkleBatchingService;

    @Inject
    private MerkleTreeService merkleTreeService;

    @Inject
    private AnchorRootCache anchorRootCache;

    @Inject
    private VerTraceRepository verTraceRepository;

    @Inject
    private QrCodeService qrCodeService;

    @Inject
    private QrScanLogService qrScanLogService;

    @Override
    public TraceView load(String code) {
        TraceData data = verTraceRepository.load(code);
        if (data == null) {
            return null;
        }
        return toTraceView(data);
    }

    private TraceView toTraceView(TraceData data) {
        List<TraceView.CertificateView> certs = null;
        if (data.getCertificates() != null) {
            certs = data.getCertificates().stream()
                    .map(c -> new TraceView.CertificateView(
                            c.getCertificateType(),
                            c.getIssuer(),
                            c.getIssueDate(),
                            c.getExpiryDate(),
                            c.getCertificateUrl()))
                    .toList();
        }
        List<TraceView.EventView> timeline = null;
        if (data.getTimeline() != null) {
            timeline = data.getTimeline().stream()
                    .map(e -> new TraceView.EventView(
                            e.getSeq(),
                            e.getEventType(),
                            e.getStatus(),
                            e.getRecordedAt(),
                            e.getEventHash(),
                            e.getPrevHash(),
                            e.getActorRef(),
                            e.getActorName(),
                            e.getNotes(),
                            e.getEventData(),
                            e.getBesuTxHash(),
                            e.getBesuBlockNumber(),
                            e.getMerkleProof()))
                    .toList();
        }
        TraceView.MetricView metric = null;
        if (data.getMetrics() != null) {
            metric = new TraceView.MetricView(
                    data.getMetrics().getStatus(),
                    data.getMetrics().getSampleSize(),
                    data.getMetrics().getPassCount(),
                    data.getMetrics().getFailCount(),
                    data.getMetrics().getTestResults(),
                    data.getMetrics().getInspectedAt());
        }
        List<TraceView.AnchorView> anchors = null;
        if (data.getAnchors() != null) {
            anchors = data.getAnchors().stream()
                    .map(a -> new TraceView.AnchorView(
                            a.getId(),
                            a.getSnapshotId(),
                            a.getChainName(),
                            a.getBlockchainTxHash(),
                            a.getBlockNumber(),
                            a.getStatus(),
                            a.getAnchoredAt(),
                            a.getExplorerUrl(),
                            a.getRequiredConfirmations()))
                    .toList();
        }
        List<TraceView.RecallView> recalls = null;
        if (data.getRecalls() != null) {
            recalls = data.getRecalls().stream()
                    .map(r -> new TraceView.RecallView(
                            r.getRecallReason(),
                            r.getInitiatedAt(),
                            r.getCompletedAt(),
                            r.getAffectedQuantity(),
                            r.getNotes()))
                    .toList();
        }
        return new TraceView(
                data.getQrCode(), data.getQrStatus(), data.getGeneratedAt(), data.getActivatedAt(),
                data.getPackageCode(), data.getWeightKg(), data.getUnitCount(),
                data.getBatchId(), data.getBatchCode(), data.getBatchStatus(),
                data.getStartDate(), data.getExpectedHarvestDate(), data.getActualHarvestDate(), data.getQuantityPlanted(),
                data.getGreenhouseId(), data.getGreenhouseName(), data.getGreenhouseLocation(),
                data.getVarietyName(), data.getVarietyDescription(), data.getGrowthCycleDays(),
                certs, timeline, metric,
                data.getRootHash(), data.getEventCount(), data.getSnapshotId(), data.getSnapshotMetadata(),
                anchors, recalls,
                data.getBatchActive(), data.getRecalled()
        );
    }

    @Override
    public ScanResultView recordScan(String code, String clientIp, String userAgent,
                                     int maxScanCount, int distinctIpThreshold, int windowMinutes) {
        try {
            QrCode qr = qrCodeService.findByCode(code);
            if (qr == null) {
                return null;
            }
            long now = System.currentTimeMillis();
            qrScanLogService.recordScan(qr, clientIp, userAgent, now);

            int newScanCount = (int) qrScanLogService.countByQrCodeId(qr.getId());
            long windowStart = now - (long) windowMinutes * 60_000L;
            long distinctIps = qrScanLogService.countDistinctIpSince(qr.getId(), windowStart);
            boolean overScanLimit = newScanCount > maxScanCount;
            boolean multiIpBurst = distinctIps >= distinctIpThreshold;
            boolean suspicious = overScanLimit || multiIpBurst;

            String warningMessage = null;
            if (multiIpBurst) {
                warningMessage = "Cảnh báo bất thường: mã QR được quét từ " + distinctIps
                        + " IP khác nhau trong " + windowMinutes + " phút (nghi ngờ sao chép tem)";
            } else if (overScanLimit) {
                warningMessage = "Cảnh báo bất thường: mã QR đã được quét " + newScanCount
                        + " lần (vượt ngưỡng " + maxScanCount + " lần)";
            }

            return ScanResultView.builder()
                    .scanCount(newScanCount)
                    .lastScannedAt(now)
                    .suspicious(suspicious)
                    .warningMessage(warningMessage)
                    .build();
        } catch (Exception e) {
            log.warn("Không ghi được scan log cho code={}: {}", code, e.getMessage());
            return null;
        }
    }

    private String batchKey(String batchCode, Long batchId) {
        return batchCode != null ? batchCode : String.valueOf(batchId);
    }

    private BlockchainClient selectClient(String chainName) {
        if (BlockchainChainUtil.isPublicChainName(chainName, blockchainConfig)) {
            return polygonClient;
        }
        return besuClient;
    }

    @Override
    public String chainDisplayName(String chainName) {
        if (BlockchainChainUtil.isPublicChainName(chainName, blockchainConfig)) {
            return "Polygon Amoy";
        }
        if (chainName == null || chainName.isBlank()
                || BlockchainChainUtil.PRIVATE_CHAIN.equalsIgnoreCase(chainName)
                || "PRIVATE".equalsIgnoreCase(chainName)) {
            return "Besu Private";
        }
        return chainName;
    }

    @Override
    public VerifyResultView verify(String code, TraceView view) {
        long checkedAt = System.currentTimeMillis();
        TraceView.AnchorView anchor = selectAnchor(view.anchors());

        String storedRoot = view.rootHash();
        boolean isPublicAnchor = anchor != null && BlockchainChainUtil.isPublicChainName(anchor.chainName(), blockchainConfig);
        Integer requiredConfirmations = anchor == null || isPublicAnchor
                ? blockchainConfig.getRequiredConfirmations()
                : blockchainConfig.getPrivateRequiredConfirmations();

        VerifyResultView.VerifyResultViewBuilder builder = VerifyResultView.builder()
                .code(code)
                .checkedAt(checkedAt)
                .recalled(Boolean.TRUE.equals(view.recalled()))
                .storedRoot(storedRoot)
                .snapshotId(view.snapshotId())
                .requiredConfirmations(requiredConfirmations);

        if (anchor != null) {
            builder.blockchainTxHash(anchor.blockchainTxHash())
                    .blockNumber(anchor.blockNumber())
                    .anchoredAt(anchor.anchoredAt())
                    .explorerUrl(explorerUrl(anchor))
                    .chainName(chainDisplayName(anchor.chainName()));
        }

        if (storedRoot == null || view.timeline() == null || view.timeline().isEmpty()) {
            return builder.result(VerifyResultStatus.UNAVAILABLE.name())
                    .message("Chưa có snapshot Merkle cho mã này").build();
        }

        TraceData rawData = verTraceRepository.load(code);
        List<CultivationEvent> targetEvents = filterSnapshotEvents(
                rawData != null ? rawData.getEvents() : List.of(),
                rawData != null ? rawData.getSnapshotMetadata() : view.snapshotMetadata());
        String computedRoot;
        try {
            String salt = rawData != null ? rawData.getBatchCode() : view.batchCode();
            computedRoot = merkleTreeService.buildTree(salt, targetEvents).merkleRoot();
        } catch (IllegalArgumentException e) {
            return builder.result(VerifyResultStatus.UNAVAILABLE.name())
                    .message("Snapshot không có sự kiện để dựng lại Merkle root").build();
        }
        builder.computedRoot(computedRoot);

        if (!storedRoot.equalsIgnoreCase(computedRoot)) {
            return builder.result(VerifyResultStatus.MISMATCH.name())
                    .message("Root trong DB khác root tính lại từ dữ liệu sự kiện — dữ liệu có thể đã bị chỉnh sửa").build();
        }

        if (anchor == null) {
            return builder.result(VerifyResultStatus.UNAVAILABLE.name())
                    .message("Chưa có anchor trên blockchain cho snapshot này").build();
        }

        BlockchainClient client = selectClient(anchor.chainName());
        if (client == null) {
            return builder.result(VerifyResultStatus.UNAVAILABLE.name())
                    .message("Chain " + anchor.chainName() + " chưa được hỗ trợ xác thực").build();
        }

        String cacheKey = (anchor.chainName() != null ? anchor.chainName() : "DEFAULT") + ":" + anchor.blockchainTxHash();
        String onChainRoot = anchorRootCache.get(cacheKey);
        if (onChainRoot == null) {
            try {
                onChainRoot = BlockchainPayloadUtil.extractMerkleRootFromInput(
                        client.getTransactionInput(anchor.blockchainTxHash()));
            } catch (Exception e) {
                log.warn("Không đọc được input giao dịch {} trên chain {}: {}",
                        anchor.blockchainTxHash(), anchor.chainName(), e.getMessage());
            }
            if (onChainRoot != null) {
                anchorRootCache.put(cacheKey, onChainRoot);
            }
        }
        builder.onChainRoot(onChainRoot);
        if (onChainRoot == null) {
            return builder.result(VerifyResultStatus.UNAVAILABLE.name())
                    .message("Không đọc được root trên " + chainDisplayName(anchor.chainName()) + ", vui lòng thử lại sau").build();
        }

        int confirmations;
        try {
            confirmations = client.getConfirmations(anchor.blockchainTxHash());
        } catch (Exception e) {
            log.warn("Không đọc được confirmations cho {}: {}", anchor.blockchainTxHash(), e.getMessage());
            return builder.result(VerifyResultStatus.UNAVAILABLE.name())
                    .message("Không kiểm tra được số block xác nhận trên " + chainDisplayName(anchor.chainName())).build();
        }
        builder.confirmations(confirmations);
        if (requiredConfirmations != null && confirmations < requiredConfirmations) {
            return builder.result(VerifyResultStatus.PENDING.name())
                    .message("Đã ghi nhận giao dịch neo, đang chờ xác nhận blockchain ("
                            + confirmations + "/" + requiredConfirmations + ")").build();
        }

        if (!onChainRoot.equalsIgnoreCase(computedRoot)) {
            return builder.result(VerifyResultStatus.MISMATCH.name())
                    .message("Root trên chain khác root tính lại — dữ liệu đã bị chỉnh sửa sau khi neo").build();
        }

        if (Boolean.TRUE.equals(view.recalled())) {
            return builder.result(VerifyResultStatus.RECALLED.name())
                    .message("Lô hàng đã bị thu hồi — không sử dụng sản phẩm từ lô này").build();
        }

        return builder.result(VerifyResultStatus.MATCH.name())
                .message("Dữ liệu khớp với root trên " + chainDisplayName(anchor.chainName()) + " — xác thực thành công").build();
    }

    @Override
    public TraceView.AnchorView selectAnchor(List<TraceView.AnchorView> anchors) {
        if (anchors == null || anchors.isEmpty()) {
            return null;
        }
        return anchors.stream()
                .filter(a -> a.blockchainTxHash() != null && !a.blockchainTxHash().isBlank())
                .max(Comparator.comparingInt(this::anchorScore)
                        .thenComparingLong(a -> a.id() != null ? a.id() : Long.MIN_VALUE))
                .orElse(null);
    }

    private int anchorScore(TraceView.AnchorView anchor) {
        int score = 0;
        if (BlockchainChainUtil.isPublicChainName(anchor.chainName(), blockchainConfig)) {
            score += 100;
        }
        if (AnchorStatus.CONFIRMED.name().equalsIgnoreCase(anchor.status())) {
            score += 50;
        }
        return score;
    }

    @Override
    public String explorerUrl(TraceView.AnchorView anchor) {
        if (anchor.explorerUrl() != null) {
            return anchor.explorerUrl();
        }
        if (anchor.blockchainTxHash() != null && BlockchainChainUtil.isPublicChainName(anchor.chainName(), blockchainConfig)) {
            return blockchainConfig.publicTxUrl(anchor.blockchainTxHash());
        }
        return null;
    }

    @Override
    public ProofBundleView buildProof(TraceView view) {
        TraceData rawData = verTraceRepository.load(view.qrCode());
        List<ProofBundleView.LeafView> leaves = new ArrayList<>();
        List<TraceView.EventView> events = view.timeline() != null ? view.timeline() : List.of();
        String batchKey = batchKey(view.batchCode(), view.batchId());

        if (rawData != null && rawData.getEvents() != null && !rawData.getEvents().isEmpty()) {
            try {
                List<CultivationEvent> targetEvents = filterSnapshotEvents(
                        rawData.getEvents(),
                        rawData.getSnapshotMetadata() != null ? rawData.getSnapshotMetadata() : view.snapshotMetadata());
                MerkleBatchingService.BatchResult batchResult = merkleBatchingService.buildBatch(targetEvents, batchKey);
                List<String> leafHashes = batchResult.leafHashes();
                for (int i = 0; i < leafHashes.size(); i++) {
                    CultivationEvent evEntity = i < targetEvents.size() ? targetEvents.get(i) : null;
                    Integer seq = evEntity != null ? evEntity.getSeq() : (i + 1);
                    String eventHash = evEntity != null
                            ? jakarta.ecofarm_backend.common.util.CanonicalJsonUtil.hashJson(evEntity.getEventData())
                            : (i < events.size() ? events.get(i).eventHash() : null);
                    List<String> proof = batchResult.proofs().get(i);
                    leaves.add(new ProofBundleView.LeafView(
                            seq,
                            eventHash,
                            leafHashes.get(i),
                            proof
                    ));
                }
            } catch (IllegalArgumentException ignored) {
            }
        }

        List<ProofBundleView.EventView> proofEvents = new ArrayList<>();
        if (view.timeline() != null) {
            for (TraceView.EventView event : view.timeline()) {
                ProofBundleView.EventPayload payload = new ProofBundleView.EventPayload(
                        event.seq(), event.eventType(), event.status(),
                        event.recordedAt(), event.eventHash(), event.actorRef());
                proofEvents.add(new ProofBundleView.EventView(event.seq(), event.eventType(), payload));
            }
        }

        TraceView.AnchorView selected = selectAnchor(view.anchors());
        AnchorResponse anchor = null;
        if (selected != null) {
            anchor = AnchorResponse.builder()
                    .id(selected.id())
                    .snapshotId(selected.snapshotId())
                    .chainName(selected.chainName())
                    .blockchainTxHash(selected.blockchainTxHash())
                    .blockNumber(selected.blockNumber())
                    .status(selected.status())
                    .anchoredAt(selected.anchoredAt())
                    .explorerUrl(explorerUrl(selected))
                    .build();
        }

        return new ProofBundleView(
                view.batchCode(),
                Hash.sha3String(batchKey),
                "keccak256",
                "RFC8785",
                batchKey,
                view.rootHash(),
                leaves,
                proofEvents,
                anchor,
                System.currentTimeMillis()
        );
    }

    @Override
    public LedgerInspectView inspectLedger(String code, TraceView view) {
        long now = System.currentTimeMillis();
        TraceView.AnchorView publicAnchor = selectAnchorByType(view.anchors(), true);
        TraceView.AnchorView privateAnchor = selectAnchorByType(view.anchors(), false);

        OnChainTxView publicLedger = publicAnchor != null && publicAnchor.blockchainTxHash() != null
                ? inspectTransaction(publicAnchor.blockchainTxHash(), "polygon")
                : null;
        OnChainTxView privateLedger = privateAnchor != null && privateAnchor.blockchainTxHash() != null
                ? inspectTransaction(privateAnchor.blockchainTxHash(), "besu")
                : null;

        List<EventLedgerEntryView> eventLedgers = new ArrayList<>();
        if (view.timeline() != null) {
            for (TraceView.EventView ev : view.timeline()) {
                OnChainTxView onChain = (ev.besuTxHash() != null && !ev.besuTxHash().isBlank())
                        ? inspectTransaction(ev.besuTxHash(), "besu")
                        : null;
                eventLedgers.add(EventLedgerEntryView.builder()
                        .seq(ev.seq())
                        .eventType(ev.eventType())
                        .eventHash(ev.eventHash())
                        .prevHash(ev.prevHash())
                        .txHash(ev.besuTxHash())
                        .onChain(onChain)
                        .build());
            }
        }

        return LedgerInspectView.builder()
                .code(code)
                .batchCode(view.batchCode())
                .rootHash(view.rootHash())
                .publicLedger(publicLedger)
                .privateLedger(privateLedger)
                .eventLedgers(eventLedgers)
                .fetchedAt(now)
                .build();
    }

    @Override
    public OnChainTxView inspectTransaction(String txHash, String chain) {
        boolean isPublic = chain != null && (
                "polygon".equalsIgnoreCase(chain.trim())
                        || "public".equalsIgnoreCase(chain.trim())
                        || BlockchainChainUtil.isPublicChainName(chain, blockchainConfig));
        String chainKey = isPublic ? "POLYGON_AMOY" : "BESU_PRIVATE";
        String display = chainDisplayName(chainKey);

        if (txHash == null || txHash.isBlank()) {
            return OnChainTxView.builder()
                    .chain(chainKey)
                    .chainDisplayName(display)
                    .txHash(txHash)
                    .status("UNAVAILABLE")
                    .error("Thiếu txHash để tra cứu")
                    .build();
        }

        try {
            Map<String, Object> info = isPublic
                    ? polygonClient.getTransactionInfo(txHash)
                    : besuClient.getTransactionInfo(txHash);
            String rawInput = stringOrNull(info.get("rawInputHex"));
            String extractedRoot = BlockchainPayloadUtil.extractMerkleRootFromInput(rawInput);
            return OnChainTxView.builder()
                    .chain(chainKey)
                    .chainDisplayName(display)
                    .txHash(txHash)
                    .status(stringOrNull(info.get("status")))
                    .blockNumber(longOrNull(info.get("blockNumber")))
                    .confirmations(longOrNull(info.get("confirmations")))
                    .gasUsed(longOrNull(info.get("gasUsed")))
                    .from(stringOrNull(info.get("from")))
                    .to(stringOrNull(info.get("to")))
                    .explorerUrl(stringOrNull(info.get("explorerUrl")))
                    .rawInputHex(rawInput)
                    .decodedPayload(stringOrNull(info.get("decodedPayload")))
                    .extractedRoot(extractedRoot)
                    .build();
        } catch (Exception e) {
            log.warn("Không đọc được giao dịch {} trên {}: {}", txHash, chainKey, e.getMessage());
            return OnChainTxView.builder()
                    .chain(chainKey)
                    .chainDisplayName(display)
                    .txHash(txHash)
                    .status("UNAVAILABLE")
                    .explorerUrl(isPublic ? blockchainConfig.publicTxUrl(txHash) : blockchainConfig.privateTxUrl(txHash))
                    .error("Không kết nối được sổ cái " + display + ": " + e.getMessage())
                    .build();
        }
    }

    private TraceView.AnchorView selectAnchorByType(List<TraceView.AnchorView> anchors, boolean publicChain) {
        if (anchors == null || anchors.isEmpty()) {
            return null;
        }
        return anchors.stream()
                .filter(a -> a.blockchainTxHash() != null && !a.blockchainTxHash().isBlank())
                .filter(a -> BlockchainChainUtil.isPublicChainName(a.chainName(), blockchainConfig) == publicChain)
                .max(Comparator.comparingInt(this::anchorScore)
                        .thenComparingLong(a -> a.id() != null ? a.id() : Long.MIN_VALUE))
                .orElse(null);
    }

    private static String stringOrNull(Object val) {
        return val instanceof String s ? s : (val != null ? String.valueOf(val) : null);
    }

    private static Long longOrNull(Object val) {
        if (val instanceof Long l) return l;
        if (val instanceof Number n) return n.longValue();
        return null;
    }

    private List<CultivationEvent> filterSnapshotEvents(List<CultivationEvent> allEvents, String metadata) {
        if (allEvents == null || allEvents.isEmpty() || metadata == null || metadata.isBlank()) {
            return allEvents != null ? allEvents : List.of();
        }
        try {
            JsonNode meta = MAPPER.readTree(metadata);
            if (!meta.hasNonNull("fromSeq") || !meta.hasNonNull("toSeq")) {
                return allEvents;
            }
            int fromSeq = meta.get("fromSeq").asInt();
            int toSeq = meta.get("toSeq").asInt();
            List<CultivationEvent> subset = allEvents.stream()
                    .filter(e -> e.getSeq() != null && e.getSeq() >= fromSeq && e.getSeq() <= toSeq)
                    .filter(e -> e.getStatus() == null || e.getStatus() == EventChainStatus.CONFIRMED)
                    .filter(e -> e.getReviewStatus() != EventReviewStatus.REJECTED)
                    .toList();
            return subset.isEmpty() ? allEvents : subset;
        } catch (Exception e) {
            return allEvents;
        }
    }
}
