package jakarta.ecofarm_backend.modules.verification.facade.impl;

import jakarta.ecofarm_backend.common.dto.response.ExceptionResponse;
import jakarta.ecofarm_backend.common.dto.response.ProofBundle;
import jakarta.ecofarm_backend.common.dto.response.ProofEvent;
import jakarta.ecofarm_backend.common.dto.response.ProofLeaf;
import jakarta.ecofarm_backend.common.dto.response.RecallInfo;
import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.common.enums.AuthenticityStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.VerificationStatus;
import jakarta.ecofarm_backend.common.util.BlockchainChainUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.service.ProofBundleView;
import jakarta.ecofarm_backend.infrastructure.service.TraceService;
import jakarta.ecofarm_backend.infrastructure.service.TraceView;
import jakarta.ecofarm_backend.modules.verification.dto.AuthenticityInfo;
import jakarta.ecofarm_backend.modules.verification.dto.BatchInfo;
import jakarta.ecofarm_backend.modules.verification.dto.BlockchainStatus;
import jakarta.ecofarm_backend.modules.verification.dto.CertificateInfo;
import jakarta.ecofarm_backend.modules.verification.dto.EventData;
import jakarta.ecofarm_backend.modules.verification.dto.GreenhouseInfo;
import jakarta.ecofarm_backend.modules.verification.dto.OnChainLedgerData;
import jakarta.ecofarm_backend.modules.verification.dto.ProofBundleResponse;
import jakarta.ecofarm_backend.modules.verification.dto.PublicTrace;
import jakarta.ecofarm_backend.modules.verification.dto.QcMetricInfo;
import jakarta.ecofarm_backend.modules.verification.dto.ScanInfo;
import jakarta.ecofarm_backend.modules.verification.dto.TraceLedgerResponse;
import jakarta.ecofarm_backend.modules.verification.dto.VarietyInfo;
import jakarta.ecofarm_backend.modules.verification.dto.VerifyResult;
import jakarta.ecofarm_backend.modules.verification.facade.TraceFacade;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.List;

@ApplicationScoped
public class TraceFacadeImpl implements TraceFacade {

    private static final Logger log = LogManager.getLogger(TraceFacadeImpl.class);

    @Inject
    private TraceService traceService;

    @Inject
    private BlockchainConfig blockchainConfig;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.qr.anomaly.max-scan-count", defaultValue = "10")
    private Integer maxScanCount;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.qr.anomaly.distinct-ip-threshold", defaultValue = "3")
    private Integer distinctIpThreshold;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.qr.anomaly.window-minutes", defaultValue = "10")
    private Integer windowMinutes;

    @Override
    public PublicTrace getTrace(String code) {
        return getTrace(code, null, null);
    }

    @Override
    public PublicTrace getTrace(String code, String clientIp, String userAgent) {
        log.debug("getTrace code={}", code);
        TraceView view = requireTrace(code);
        PublicTrace trace = mapToResponse(view);
        trace.setScanInfo(recordScan(code, clientIp, userAgent));
        return trace;
    }

    @Override
    public VerifyResult verifyTrace(String code) {
        TraceView view = requireTrace(code);
        return mapVerifyResult(traceService.verify(code, view));
    }

    @Override
    public ProofBundleResponse getProofBundle(String code) {
        TraceView view = requireTrace(code);
        return ProofBundleResponse.builder()
                .code(view.qrCode())
                .trace(mapToResponse(view))
                .proof(mapProof(traceService.buildProof(view)))
                .verification(mapVerifyResult(traceService.verify(code, view)))
                .build();
    }

    @Override
    public TraceLedgerResponse getLedger(String code) {
        TraceView view = requireTrace(code);
        TraceService.LedgerInspectView ledger = traceService.inspectLedger(code, view);
        return TraceLedgerResponse.builder()
                .code(ledger.code())
                .batchCode(ledger.batchCode())
                .rootHash(ledger.rootHash())
                .publicLedger(mapOnChain(ledger.publicLedger()))
                .privateLedger(mapOnChain(ledger.privateLedger()))
                .eventLedgers(ledger.eventLedgers() == null ? List.of() : ledger.eventLedgers().stream()
                        .map(entry -> TraceLedgerResponse.EventLedgerEntry.builder()
                                .seq(entry.seq())
                                .eventType(entry.eventType())
                                .eventHash(entry.eventHash())
                                .prevHash(entry.prevHash())
                                .txHash(entry.txHash())
                                .onChain(mapOnChain(entry.onChain()))
                                .build())
                        .toList())
                .fetchedAt(ledger.fetchedAt())
                .build();
    }

    @Override
    public OnChainLedgerData getTransactionOnChain(String txHash, String chain) {
        return mapOnChain(traceService.inspectTransaction(txHash, chain));
    }

    private OnChainLedgerData mapOnChain(TraceService.OnChainTxView tx) {
        if (tx == null) {
            return null;
        }
        return OnChainLedgerData.builder()
                .chain(tx.chain())
                .chainDisplayName(tx.chainDisplayName())
                .txHash(tx.txHash())
                .status(tx.status())
                .blockNumber(tx.blockNumber())
                .confirmations(tx.confirmations())
                .gasUsed(tx.gasUsed())
                .from(tx.from())
                .to(tx.to())
                .explorerUrl(tx.explorerUrl())
                .rawInputHex(tx.rawInputHex())
                .decodedPayload(tx.decodedPayload())
                .extractedRoot(tx.extractedRoot())
                .error(tx.error())
                .build();
    }

    private TraceView requireTrace(String code) {
        TraceView view = traceService.load(code);
        if (view == null) {
            throw qrNotFound();
        }
        return view;
    }

    private ScanInfo recordScan(String code, String clientIp, String userAgent) {
        TraceService.ScanResultView result = traceService.recordScan(
                code, clientIp, userAgent, maxScanCount, distinctIpThreshold, windowMinutes);
        if (result == null) {
            return null;
        }
        return ScanInfo.builder()
                .scanCount(result.scanCount())
                .lastScannedAt(result.lastScannedAt())
                .suspicious(result.suspicious())
                .warningMessage(result.warningMessage())
                .build();
    }

    private WebApplicationException qrNotFound() {
        return new WebApplicationException(
                Response.status(Response.Status.NOT_FOUND)
                        .type(MediaType.APPLICATION_JSON)
                        .entity(ExceptionResponse.builder()
                                .code(Response.Status.NOT_FOUND.getStatusCode())
                                .errorCode(ErrorCode.QR_NOT_FOUND.name())
                                .message("Không tìm thấy mã truy xuất")
                                .isSuccess(false)
                                .build())
                        .build());
    }

    private PublicTrace mapToResponse(TraceView view) {
        PublicTrace.PublicTraceBuilder trace = PublicTrace.builder()
                .code(view.qrCode())
                .authenticity(AuthenticityInfo.builder()
                        .status(AuthenticityStatus.LEGACY_UNSIGNED.name())
                        .build())
                .certificates(mapCertificates(view.certificates()))
                .metrics(mapMetrics(view.metrics()))
                .timeline(mapTimeline(view.timeline()));

        if (view.batchCode() != null) {
            BatchInfo batch = BatchInfo.builder()
                    .batchCode(view.batchCode())
                    .status(view.batchStatus())
                    .varietyName(view.varietyName())
                    .greenhouseName(view.greenhouseName())
                    .greenhouseLocation(view.greenhouseLocation())
                    .startDate(view.startDate())
                    .expectedHarvestDate(view.expectedHarvestDate())
                    .actualHarvestDate(view.actualHarvestDate())
                    .quantityPlanted(view.quantityPlanted())
                    .active(view.batchActive())
                    .recalled(view.recalled())
                    .build();
            trace.batch(batch);
        }

        if (view.varietyName() != null) {
            trace.variety(VarietyInfo.builder()
                    .name(view.varietyName())
                    .description(view.varietyDescription())
                    .growthCycleDays(view.growthCycleDays())
                    .build());
        }
        if (view.greenhouseName() != null) {
            trace.greenhouse(GreenhouseInfo.builder()
                    .name(view.greenhouseName())
                    .location(view.greenhouseLocation())
                    .build());
        }

        if (view.rootHash() != null) {
            trace.blockchain(mapBlockchain(view));
        }
        if (view.recalls() != null && !view.recalls().isEmpty()) {
            trace.recall(mapRecall(view.recalls().get(0)));
        }
        return trace.build();
    }

    private List<CertificateInfo> mapCertificates(List<TraceView.CertificateView> certificates) {
        if (certificates == null) {
            return null;
        }
        return certificates.stream().map(certificate -> CertificateInfo.builder()
                .certificateType(certificate.certificateType())
                .issuer(certificate.issuer())
                .issueDate(certificate.issueDate())
                .expiryDate(certificate.expiryDate())
                .certificateUrl(certificate.certificateUrl())
                .build()).toList();
    }

    private QcMetricInfo mapMetrics(TraceView.MetricView metrics) {
        if (metrics == null) {
            return null;
        }
        return QcMetricInfo.builder()
                .status(metrics.status())
                .sampleSize(metrics.sampleSize())
                .passCount(metrics.passCount())
                .failCount(metrics.failCount())
                .testResults(metrics.testResults())
                .inspectedAt(metrics.inspectedAt())
                .build();
    }

    private List<EventData> mapTimeline(List<TraceView.EventView> timeline) {
        if (timeline == null) {
            return null;
        }
        return timeline.stream().map(event -> EventData.builder()
                .seq(event.seq())
                .eventType(event.eventType())
                .status(event.status())
                .recordedAt(event.recordedAt())
                .eventHash(event.eventHash())
                .prevHash(event.prevHash())
                .actorRef(event.actorRef())
                .actorName(event.actorName())
                .notes(event.notes())
                .eventData(event.eventData())
                .besuTxHash(event.besuTxHash())
                .besuBlockNumber(event.besuBlockNumber())
                .merkleProof(event.merkleProof())
                .build()).toList();
    }

    private BlockchainStatus mapBlockchain(TraceView view) {
        TraceView.AnchorView anchor = traceService.selectAnchor(view.anchors());
        TraceView.AnchorView privateAnchor = findAnchor(view.anchors(), false);
        TraceView.AnchorView publicAnchor = findAnchor(view.anchors(), true);

        VerificationStatus status = VerificationStatus.UNVERIFIED;
        String chainName = null;
        String txHash = null;
        Long anchoredAt = null;
        String explorerUrl = null;

        if (anchor != null) {
            chainName = traceService.chainDisplayName(anchor.chainName());
            txHash = anchor.blockchainTxHash();
            anchoredAt = anchor.anchoredAt();
            explorerUrl = traceService.explorerUrl(anchor);
            if (AnchorStatus.CONFIRMED.name().equalsIgnoreCase(anchor.status())) {
                status = VerificationStatus.VERIFIED;
            } else if (AnchorStatus.PENDING.name().equalsIgnoreCase(anchor.status())
                    || AnchorStatus.SUBMITTED.name().equalsIgnoreCase(anchor.status())) {
                status = VerificationStatus.PENDING;
            }
        }

        return BlockchainStatus.builder()
                .anchored(VerificationStatus.VERIFIED == status)
                .chainName(chainName)
                .rootHash(view.rootHash())
                .blockchainTxHash(txHash)
                .anchoredAt(anchoredAt)
                .explorerUrl(explorerUrl)
                .status(status.name())
                .eventCount(view.eventCount())
                .blockNumber(anchor != null ? anchor.blockNumber() : null)
                .privateTxHash(privateAnchor != null ? privateAnchor.blockchainTxHash() : null)
                .privateBlockNumber(privateAnchor != null ? privateAnchor.blockNumber() : null)
                .privateStatus(privateAnchor != null ? privateAnchor.status() : null)
                .publicTxHash(publicAnchor != null ? publicAnchor.blockchainTxHash() : null)
                .publicBlockNumber(publicAnchor != null ? publicAnchor.blockNumber() : null)
                .publicStatus(publicAnchor != null ? publicAnchor.status() : null)
                .publicExplorerUrl(publicAnchor != null ? traceService.explorerUrl(publicAnchor) : null)
                .build();
    }

    private TraceView.AnchorView findAnchor(List<TraceView.AnchorView> anchors, boolean publicChain) {
        if (anchors == null || anchors.isEmpty()) {
            return null;
        }
        return anchors.stream()
                .filter(a -> a.blockchainTxHash() != null && !a.blockchainTxHash().isBlank())
                .filter(a -> BlockchainChainUtil.isPublicChainName(a.chainName(), blockchainConfig) == publicChain)
                .findFirst()
                .orElse(null);
    }

    private RecallInfo mapRecall(TraceView.RecallView recall) {
        return RecallInfo.builder()
                .recallReason(recall.recallReason())
                .initiatedAt(recall.initiatedAt())
                .completedAt(recall.completedAt())
                .affectedQuantity(recall.affectedQuantity())
                .notes(recall.notes())
                .build();
    }

    private VerifyResult mapVerifyResult(TraceService.VerifyResultView view) {
        return VerifyResult.builder()
                .code(view.code())
                .result(view.result())
                .storedRoot(view.storedRoot())
                .computedRoot(view.computedRoot())
                .onChainRoot(view.onChainRoot())
                .blockchainTxHash(view.blockchainTxHash())
                .blockNumber(view.blockNumber())
                .anchoredAt(view.anchoredAt())
                .explorerUrl(view.explorerUrl())
                .chainName(view.chainName())
                .confirmations(view.confirmations())
                .requiredConfirmations(view.requiredConfirmations())
                .snapshotId(view.snapshotId())
                .recalled(view.recalled())
                .checkedAt(view.checkedAt())
                .message(view.message())
                .build();
    }

    private ProofBundle mapProof(ProofBundleView view) {
        return ProofBundle.builder()
                .batchCode(view.batchCode())
                .batchIdHash(view.batchIdHash())
                .hashAlgorithm(view.hashAlgorithm())
                .canonicalization(view.canonicalization())
                .salt(view.salt())
                .merkleRoot(view.merkleRoot())
                .leaves(view.leaves().stream().map(this::mapProofLeaf).toList())
                .events(view.events().stream().map(this::mapProofEvent).toList())
                .anchor(view.anchor())
                .generatedAt(view.generatedAt())
                .build();
    }

    private ProofLeaf mapProofLeaf(ProofBundleView.LeafView view) {
        return ProofLeaf.builder()
                .seq(view.seq())
                .eventHash(view.eventHash())
                .leaf(view.leaf())
                .proof(view.proof())
                .build();
    }

    private ProofEvent mapProofEvent(ProofBundleView.EventView view) {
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

    static boolean isQrExpired(long iatEpochSeconds, long nowEpochSeconds, int expiryDays) {
        return TraceService.isQrExpired(iatEpochSeconds, nowEpochSeconds, expiryDays);
    }
}
