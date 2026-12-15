package jakarta.ecofarm_backend.infrastructure.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.enums.AnchorStatus;
import jakarta.ecofarm_backend.common.enums.BatchEvent;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.ErrorCode;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.OutboxTarget;
import jakarta.ecofarm_backend.common.enums.QrCodeStatus;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.common.exception.EntityNotFoundException;
import jakarta.ecofarm_backend.common.util.BlockchainChainUtil;
import jakarta.ecofarm_backend.common.util.MerkleHashUtil;
import jakarta.ecofarm_backend.config.BlockchainConfig;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.AuditLog;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Fruit;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.PackageEntity;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.AnchorRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.AuditLogRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.BatchRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.CultivationEventRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.MerkleSnapshotRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.PackageRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.QrCodeRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.QrScanLogRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.UserRepository;
import jakarta.ecofarm_backend.infrastructure.service.ActivationResult;
import jakarta.ecofarm_backend.infrastructure.service.ExportedBatchPageResult;
import jakarta.ecofarm_backend.infrastructure.service.ExportedBatchView;
import jakarta.ecofarm_backend.infrastructure.service.ExtraQrResult;
import jakarta.ecofarm_backend.infrastructure.service.FruitService;
import jakarta.ecofarm_backend.infrastructure.service.MerkleBatchingService;
import jakarta.ecofarm_backend.infrastructure.service.MerkleTreeService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.PackagingService;
import jakarta.ecofarm_backend.infrastructure.service.QrCodePageResult;
import jakarta.ecofarm_backend.infrastructure.service.QrExportResult;
import jakarta.ecofarm_backend.infrastructure.service.QrLabelExportService;
import jakarta.ecofarm_backend.infrastructure.service.QrLabelView;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.web3j.crypto.Hash;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@ApplicationScoped
public class PackagingServiceImpl implements PackagingService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern APP_QR_CODE = Pattern.compile("^[0-9A-Za-z]{24}$");
    private static final int BATCH_QR_LABEL_COUNT = 1;

    @Inject
    BatchRepository batchRepository;

    @Inject
    CultivationEventRepository cultivationEventRepository;

    @Inject
    PackageRepository packageRepository;

    @Inject
    QrCodeRepository qrCodeRepository;

    @Inject
    QrScanLogRepository qrScanLogRepository;

    @Inject
    MerkleSnapshotRepository snapshotRepository;

    @Inject
    AnchorRepository anchorRepository;

    @Inject
    UserRepository userRepository;

    @Inject
    AuditLogRepository auditLogRepository;

    @Inject
    OutboxEventService outboxEventService;

    @Inject
    MerkleTreeService merkleTreeService;

    @Inject
    MerkleBatchingService merkleBatchingService;

    @Inject
    QrLabelExportService qrLabelExportService;

    @Inject
    FruitService fruitService;

    @Inject
    BlockchainConfig blockchainConfig;

    @Inject
    @ConfigProperty(name = "nlu.eco.farm.frontend.base.url", defaultValue = "http://localhost:3000")
    String frontendBaseUrl;

    @Override
    @Transactional
    public ActivationResult activateBatch(Long batchId, Integer unitCount, BigDecimal weightKg,
                                          String notes, Long version, Long actorId) {
        return activateBatch(batchId, unitCount, weightKg, notes, version, actorId, null);
    }

    @Override
    @Transactional
    public ActivationResult activateBatch(Long batchId, Integer unitCount, BigDecimal weightKg,
                                          String notes, Long version, Long actorId, Boolean publishPublic) {
        Batch batch = batchRepository.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }

        if (version != null && batch.getVersion() != null && !version.equals(batch.getVersion())) {
            throw new ConflictException(ErrorCode.OPTIMISTIC_LOCK_CONFLICT,
                    List.of("Expected version " + batch.getVersion() + " but got " + version));
        }

        List<CultivationEvent> events = cultivationEventRepository.findByBatchIdOrderBySeqAsc(batchId);
        List<String> missing = validateActivationPreconditions(batch, events);
        if (!missing.isEmpty()) {
            throw new ConflictException(ErrorCode.ACTIVATION_PRECONDITION_FAILED, missing);
        }

        long now = System.currentTimeMillis();

        PackageEntity pkg = new PackageEntity();
        pkg.setBatch(batch);
        pkg.setPackageCode("PKG-" + (batch.getBatchCode() != null ? batch.getBatchCode() : batchId) + "-" + now);
        pkg.setWeightKg(weightKg);
        int safeUnitCount = (unitCount != null && unitCount > 0) ? unitCount : 1;
        pkg.setUnitCount(safeUnitCount);
        pkg.setNotes(notes);
        pkg.setPackedBy(actorId != null ? userRepository.findById(actorId).orElse(null) : null);
        pkg.setPackedAt(now);
        packageRepository.persist(pkg);

        boolean alreadyAnchoredOnPublic = hasExistingPublicAnchor(batchId);
        String batchKey = batch.getBatchCode() != null ? batch.getBatchCode() : String.valueOf(batchId);
        String batchIdHash = Hash.sha3String(batchKey);

        List<CultivationEvent> anchorableEvents = events.stream()
                .filter(e -> e.getStatus() != EventChainStatus.SUPERSEDED
                        && e.getReviewStatus() != EventReviewStatus.REJECTED)
                .toList();
        if (anchorableEvents.isEmpty()) {
            anchorableEvents = events;
        }
        String lastEventHash = resolveLastEventHash(anchorableEvents);

        String rootHash;
        int eventCount;
        int fromSeq = anchorableEvents.isEmpty() || anchorableEvents.get(0).getSeq() == null ? 1 : anchorableEvents.get(0).getSeq();
        int toSeq = anchorableEvents.isEmpty() || anchorableEvents.get(anchorableEvents.size() - 1).getSeq() == null
                ? anchorableEvents.size()
                : anchorableEvents.get(anchorableEvents.size() - 1).getSeq();
        String snapshotMetadata = null;
        if (merkleBatchingService != null) {
            MerkleBatchingService.BatchResult batchResult = merkleBatchingService.buildBatch(anchorableEvents, batchKey);
            rootHash = batchResult.merkleRoot();
            eventCount = batchResult.count();
            fromSeq = batchResult.fromSeq();
            toSeq = batchResult.toSeq();
            List<List<String>> proofs = batchResult.proofs();
            for (int i = 0; i < anchorableEvents.size(); i++) {
                CultivationEvent ev = anchorableEvents.get(i);
                if (i < proofs.size()) {
                    ev.setMerkleProof(toJson(proofs.get(i)));
                    cultivationEventRepository.save(ev);
                }
            }
            Map<String, Object> metaMap = new LinkedHashMap<>();
            metaMap.put("fromSeq", fromSeq);
            metaMap.put("toSeq", toSeq);
            metaMap.put("count", eventCount);
            metaMap.put("batchIdHash", batchIdHash);
            metaMap.put("proofs", proofs);
            snapshotMetadata = toJson(metaMap);
        } else {
            MerkleTreeService.MerkleResult merkle = merkleTreeService.buildTree(batch.getBatchCode(), anchorableEvents);
            rootHash = merkle.merkleRoot();
            eventCount = merkle.leafHashes().size();
        }

        MerkleSnapshot snapshot = MerkleSnapshot.builder()
                .batch(batch)
                .rootHash(rootHash)
                .snapshotAt(now)
                .eventCount(eventCount)
                .metadata(snapshotMetadata)
                .build();
        snapshotRepository.persist(snapshot);

        BatchStatus currentStatus = batch.getStatus() != null ? batch.getStatus() : BatchStatus.HARVESTED;
        if (currentStatus.canFire(BatchEvent.START_ANCHORING)) {
            batch.fire(BatchEvent.START_ANCHORING);
        } else {
            batch.applyStatus(BatchStatus.ANCHORING);
        }
        batchRepository.save(batch);

        Anchor privateAnchor = Anchor.builder()
                .snapshot(snapshot)
                .chainName(BlockchainChainUtil.privateChainName(blockchainConfig))
                .status(AnchorStatus.PENDING)
                .build();
        anchorRepository.persist(privateAnchor);

        boolean hasPublicEndpoint = blockchainConfig != null
                && blockchainConfig.getPublicRpcEndpoint() != null
                && !blockchainConfig.getPublicRpcEndpoint().isBlank();
        boolean publishToPublic = Boolean.TRUE.equals(publishPublic)
                || (publishPublic == null && hasPublicEndpoint);

        if (publishToPublic && hasPublicEndpoint) {
            Anchor publicAnchor = Anchor.builder()
                    .snapshot(snapshot)
                    .chainName(BlockchainChainUtil.publicChainName(blockchainConfig))
                    .status(AnchorStatus.PENDING)
                    .build();
            anchorRepository.persist(publicAnchor);
        }

        int nextSeq = outboxEventService.findNextSeqByBatchIdHash(batchIdHash);
        String eventPayload = buildFinalizePayload(batch, batchIdHash, snapshot, pkg, rootHash, lastEventHash, fromSeq, toSeq, eventCount, alreadyAnchoredOnPublic);
        OutboxEvent outbox = OutboxEvent.builder()
                .batchIdHash(batchIdHash)
                .seq(nextSeq)
                .targetChain(publishToPublic ? OutboxTarget.BOTH : OutboxTarget.PRIVATE)
                .payload(eventPayload)
                .status(OutboxEvent.OutboxStatus.PENDING)
                .retryCount(0)
                .build();
        outboxEventService.persist(outbox);

        Map<String, Object> auditDetail = new LinkedHashMap<>();
        auditDetail.put("packageId", pkg.getId());
        auditDetail.put("packageCode", pkg.getPackageCode());
        auditDetail.put("unitCount", pkg.getUnitCount());
        if (pkg.getWeightKg() != null) {
            auditDetail.put("weightKg", pkg.getWeightKg());
        }
        auditDetail.put("publishPublic", publishToPublic);
        auditDetail.put("snapshotId", snapshot.getId());
        auditDetail.put("rootHash", rootHash);
        auditDetail.put("eventCount", eventCount);
        auditDetail.put("outboxId", outbox.getId());

        return new ActivationResult(batch, pkg, snapshot, rootHash, eventCount, outbox.getId(), auditDetail);
    }

    @Override
    @Transactional
    public ActivationResult activateBatchV2(Long batchId, Integer unitCount, BigDecimal weightKg,
                                            String notes, Long version, Long actorId, Boolean publishPublic) {
        ActivationResult result = activateBatch(batchId, unitCount, weightKg, notes, version, actorId, publishPublic);

        PackageEntity pkg = result.pkg();
        long now = pkg.getPackedAt() != null ? pkg.getPackedAt() : System.currentTimeMillis();
        QrCode sharedQr = generateQrBatch(pkg, BATCH_QR_LABEL_COUNT, QrCodeStatus.GENERATED, now).get(0);

        int safeUnitCount = pkg.getUnitCount() != null ? pkg.getUnitCount() : 0;
        List<Fruit> fruits = fruitService.generateForQrCode(sharedQr, safeUnitCount);

        Map<String, Object> auditDetail = new LinkedHashMap<>(result.auditDetail());
        auditDetail.put("qrCodeId", sharedQr.getId());
        auditDetail.put("qrCode", sharedQr.getQrCode());
        auditDetail.put("fruitCount", fruits.size());

        return new ActivationResult(
                result.batch(),
                pkg,
                result.snapshot(),
                result.rootHash(),
                result.eventCount(),
                result.outboxId(),
                auditDetail);
    }

    @Override
    @Transactional
    public QrExportResult prepareQrExport(Long batchId, boolean reprint, Integer fromSerial, Integer toSerial, String format) {
        Batch batch = batchRepository.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }

        if (batch.getStatus() != BatchStatus.ACTIVE) {
            throw new ConflictException(ErrorCode.BATCH_NOT_ACTIVE, List.of("Batch status is '" + batch.getStatus() + "', required 'ACTIVE'"));
        }

        PackageEntity pkg = packageRepository.findLatestByBatchId(batchId);
        if (pkg == null) {
            throw new EntityNotFoundException(ErrorCode.PACKAGE_NOT_FOUND);
        }
        int unitCount = pkg.getUnitCount() != null ? pkg.getUnitCount() : 0;

        if ((fromSerial != null && fromSerial < 1)
                || (toSerial != null && toSerial < 1)
                || (fromSerial != null && toSerial != null && fromSerial > toSerial)) {
            throw new ConflictException(ErrorCode.INVALID_SERIAL_RANGE,
                    List.of("Invalid serial range: fromSerial=" + fromSerial + ", toSerial=" + toSerial));
        }

        long now = System.currentTimeMillis();
        requireSignableSnapshot(batchId);
        List<QrCode> existing = qrCodeRepository.findByPackageIdOrderByIdAsc(pkg.getId());
        List<QrCode> codesToPrint;

        String auditAction;
        Map<String, Object> auditDetail;

        if (existing.isEmpty()) {
            List<QrCode> generated = generateQrBatch(pkg, BATCH_QR_LABEL_COUNT, QrCodeStatus.PRINTED, now);
            codesToPrint = generated;

            auditAction = "QR_GENERATED";
            auditDetail = new LinkedHashMap<>();
            auditDetail.put("batchId", batchId);
            auditDetail.put("unitCount", unitCount);
            auditDetail.put("printedCount", BATCH_QR_LABEL_COUNT);
            auditDetail.put("format", normalizeFormat(format));
        } else {
            QrCode primary = existing.get(0);
            if (!reprint && primary.getStatus() != QrCodeStatus.GENERATED) {
                throw new ConflictException(ErrorCode.QR_ALREADY_GENERATED,
                        List.of("Batch QR label already generated. Pass reprint=true to reprint."));
            }

            ensureScannableCode(primary);
            primary.applyStatus(QrCodeStatus.PRINTED);
            if (primary.getActivatedAt() == null) {
                primary.setActivatedAt(now);
            }
            qrCodeRepository.merge(primary);
            codesToPrint = List.of(primary);

            auditAction = reprint ? "QR_REPRINT" : "QR_GENERATED";
            auditDetail = new LinkedHashMap<>();
            auditDetail.put("batchId", batchId);
            auditDetail.put("printedCount", BATCH_QR_LABEL_COUNT);
            auditDetail.put("fromSerial", 1);
            auditDetail.put("toSerial", 1);
            auditDetail.put("format", normalizeFormat(format));
        }

        String normalizedFormat = normalizeFormat(format);
        return new QrExportResult(batch, pkg, codesToPrint, normalizedFormat, reprint, auditAction, auditDetail);
    }

    @Override
    public QrLabelView previewQrLabel(Long batchId, Integer serial) {
        Batch batch = batchRepository.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }

        if (!isQrViewableStatus(batch.getStatus())) {
            throw new ConflictException(ErrorCode.BATCH_NOT_ACTIVE,
                    List.of("Batch status is '" + batch.getStatus() + "', required 'ACTIVE', 'ANCHORING', 'SHIPPED', or 'RECALLED'"));
        }

        PackageEntity pkg = packageRepository.findLatestByBatchId(batchId);
        if (pkg == null) {
            throw new EntityNotFoundException(ErrorCode.PACKAGE_NOT_FOUND);
        }

        long now = System.currentTimeMillis();
        QrCode qr = ensureSingleBatchQrCode(pkg, QrCodeStatus.GENERATED, now);
        if (ensureScannableCode(qr)) {
            qr = qrCodeRepository.merge(qr);
        }

        return qrLabelExportService.buildLabelPreview(batch, pkg.getId(), qr, 1, frontendBaseUrl);
    }

    @Override
    public List<QrLabelView> listQrLabels(Long batchId) {
        Batch batch = batchRepository.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }

        if (!isQrViewableStatus(batch.getStatus())) {
            throw new ConflictException(ErrorCode.BATCH_NOT_ACTIVE,
                    List.of("Batch status is '" + batch.getStatus() + "', required 'ACTIVE', 'ANCHORING', 'SHIPPED', or 'RECALLED'"));
        }

        PackageEntity pkg = packageRepository.findLatestByBatchId(batchId);
        if (pkg == null) {
            throw new EntityNotFoundException(ErrorCode.PACKAGE_NOT_FOUND);
        }

        requireSignableSnapshot(batchId);
        long now = System.currentTimeMillis();
        QrCode qr = ensureSingleBatchQrCode(pkg, QrCodeStatus.GENERATED, now);
        return List.of(qrLabelExportService.buildLabelPreview(batch, pkg.getId(), qr, 1, frontendBaseUrl));
    }

    @Override
    public List<QrLabelView> listQrLabelsV2(Long batchId) {
        Batch batch = batchRepository.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }

        if (!isQrViewableStatus(batch.getStatus())) {
            throw new ConflictException(ErrorCode.BATCH_NOT_ACTIVE,
                    List.of("Batch status is '" + batch.getStatus() + "', required 'ACTIVE', 'ANCHORING', 'SHIPPED', or 'RECALLED'"));
        }

        PackageEntity pkg = packageRepository.findLatestByBatchId(batchId);
        if (pkg == null) {
            throw new EntityNotFoundException(ErrorCode.PACKAGE_NOT_FOUND);
        }

        List<QrCode> existing = qrCodeRepository.findByPackageIdOrderByIdAsc(pkg.getId());
        if (existing.isEmpty()) {
            return List.of();
        }

        QrCode sharedQr = existing.get(0);
        List<Fruit> fruits = fruitService.findByQrCodeIdOrderBySerialNoAsc(sharedQr.getId());
        if (fruits.isEmpty()) {
            return List.of(qrLabelExportService.buildLabelPreview(batch, pkg.getId(), sharedQr, 1, frontendBaseUrl));
        }

        List<QrLabelView> views = new ArrayList<>(fruits.size());
        for (Fruit fruit : fruits) {
            views.add(qrLabelExportService.buildLabelPreview(
                    batch, pkg.getId(), sharedQr, fruit.getSerialNo(), frontendBaseUrl));
        }
        return views;
    }

    private QrCode ensureSingleBatchQrCode(PackageEntity pkg, QrCodeStatus initialStatus, long now) {
        List<QrCode> existing = qrCodeRepository.findByPackageIdOrderByIdAsc(pkg.getId());
        if (existing.isEmpty()) {
            requireSignableSnapshot(pkg.getBatch().getId());
            return generateQrBatch(pkg, BATCH_QR_LABEL_COUNT, initialStatus, now).get(0);
        }
        return existing.get(0);
    }

    @Override
    public QrCodePageResult findQrCodesPage(Long batchId, int page, int size, String keyword) {
        Batch batch = batchRepository.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }
        if (!isQrViewableStatus(batch.getStatus())) {
            throw new ConflictException(ErrorCode.BATCH_NOT_ACTIVE,
                    List.of("Batch status is '" + batch.getStatus() + "', required 'ACTIVE', 'ANCHORING', 'SHIPPED', or 'RECALLED'"));
        }

        PackageEntity pkg = packageRepository.findLatestByBatchId(batchId);
        if (pkg == null) {
            return new QrCodePageResult(batch, null, List.of(), 0, 0, 0, 0, Map.of(), Map.of(), Map.of());
        }

        int safeSize = Math.min(Math.max(size, 1), 100);
        int safePage = Math.max(page, 0);
        String normalizedKeyword = (keyword == null || keyword.isBlank()) ? null : keyword.trim();

        List<QrCode> codes = qrCodeRepository.findPageByPackageId(
                pkg.getId(), normalizedKeyword, safePage * safeSize, safeSize);
        long total = qrCodeRepository.countPageByPackageId(pkg.getId(), normalizedKeyword);

        int totalCodes = qrCodeRepository.countByPackageId(pkg.getId());
        int printedCodes = qrCodeRepository.countByPackageIdAndStatus(pkg.getId(), QrCodeStatus.PRINTED);
        long totalScans = qrScanLogRepository != null ? qrScanLogRepository.countByPackageId(pkg.getId()) : 0L;

        Map<Long, Integer> serialByQrId = new LinkedHashMap<>();
        if (normalizedKeyword == null) {
            for (int i = 0; i < codes.size(); i++) {
                QrCode qr = codes.get(i);
                if (qr.getId() != null) {
                    serialByQrId.put(qr.getId(), safePage * safeSize + i + 1);
                }
            }
        } else {
            List<QrCode> allPkgCodes = qrCodeRepository.findByPackageIdOrderByIdAsc(pkg.getId());
            Map<Long, Integer> allSerials = new LinkedHashMap<>();
            for (int i = 0; i < allPkgCodes.size(); i++) {
                if (allPkgCodes.get(i).getId() != null) {
                    allSerials.put(allPkgCodes.get(i).getId(), i + 1);
                }
            }
            for (QrCode qr : codes) {
                if (qr.getId() != null) {
                    serialByQrId.put(qr.getId(), allSerials.getOrDefault(qr.getId(), 0));
                }
            }
        }

        Map<Long, Long> scanCountByQrId = new LinkedHashMap<>();
        Map<Long, Long> lastScannedAtByQrId = new LinkedHashMap<>();
        if (qrScanLogRepository != null) {
            for (QrCode qr : codes) {
                if (qr.getId() != null) {
                    scanCountByQrId.put(qr.getId(), qrScanLogRepository.countByQrCodeId(qr.getId()));
                    lastScannedAtByQrId.put(qr.getId(), qrScanLogRepository.findLastScannedAtByQrCodeId(qr.getId()));
                }
            }
        }

        return new QrCodePageResult(batch, pkg, codes, total, totalCodes, printedCodes, totalScans,
                scanCountByQrId, lastScannedAtByQrId, serialByQrId);
    }

    @Override
    public ExportedBatchPageResult findExportedBatches(String batchCodeFilter, Long lastIndex, int limit) {
        List<Batch> rows = batchRepository.findExportedPage(batchCodeFilter, lastIndex, limit);
        boolean hasMore = rows.size() > limit;
        List<Batch> page = hasMore ? rows.subList(0, limit) : rows;

        List<ExportedBatchView> content = new ArrayList<>();
        for (Batch b : page) {
            PackageEntity pkg = packageRepository.findLatestByBatchId(b.getId());

            int qrTotal = 0;
            int qrPrinted = 0;
            int qrGenerated = 0;
            int qrSuperseded = 0;
            int reprintTotal = 0;
            if (pkg != null) {
                qrTotal = qrCodeRepository.countByPackageId(pkg.getId());
                qrPrinted = qrCodeRepository.countByPackageIdAndStatus(pkg.getId(), QrCodeStatus.PRINTED);
                qrGenerated = qrCodeRepository.countByPackageIdAndStatus(pkg.getId(), QrCodeStatus.GENERATED);
                qrSuperseded = qrCodeRepository.countByPackageIdAndStatus(pkg.getId(), QrCodeStatus.SUPERSEDED);
                if (auditLogRepository != null) {
                    reprintTotal = (int) auditLogRepository.findByEntityAndEntityIdOrderByIdDesc("packages", pkg.getId(), 500)
                            .stream()
                            .filter(log -> "QR_REPRINT".equals(log.getAction()))
                            .count();
                }
            }

            Anchor privateAnchor = null;
            Anchor publicAnchor = null;
            MerkleSnapshot snapshot = snapshotRepository.findByBatchId(b.getId());
            if (snapshot != null) {
                for (Anchor anchor : anchorRepository.findBySnapshotId(snapshot.getId())) {
                    if (BlockchainChainUtil.isPublicChainName(anchor.getChainName(), blockchainConfig)) {
                        if (publicAnchor == null || (anchor.getId() != null && publicAnchor.getId() != null && anchor.getId() > publicAnchor.getId())) {
                            publicAnchor = anchor;
                        }
                    } else if (privateAnchor == null || (anchor.getId() != null && privateAnchor.getId() != null && anchor.getId() > privateAnchor.getId())) {
                        privateAnchor = anchor;
                    }
                }
            }

            Anchor displayAnchor = (publicAnchor != null && publicAnchor.getBlockchainTxHash() != null)
                    ? publicAnchor : privateAnchor;

            content.add(new ExportedBatchView(
                    b.getId(),
                    b.getBatchCode(),
                    b.getStatus() != null ? b.getStatus().name() : null,
                    b.getGreenhouse() != null ? b.getGreenhouse().getName() : null,
                    b.getVariety() != null ? b.getVariety().getName() : null,
                    b.getActualHarvestDate(),
                    pkg != null ? pkg.getPackedAt() : null,
                    pkg != null ? pkg.getId() : null,
                    pkg != null ? pkg.getPackageCode() : null,
                    pkg != null ? pkg.getWeightKg() : null,
                    pkg != null ? pkg.getUnitCount() : null,
                    qrTotal,
                    qrPrinted,
                    qrGenerated,
                    qrSuperseded,
                    reprintTotal,
                    displayAnchor != null && displayAnchor.getStatus() != null ? displayAnchor.getStatus().name() : null,
                    privateAnchor != null ? privateAnchor.getBlockchainTxHash() : null,
                    publicAnchor != null ? publicAnchor.getBlockchainTxHash() : null
            ));
        }

        Long lastIdx = content.isEmpty() ? null : content.get(content.size() - 1).batchId();
        return new ExportedBatchPageResult(content, lastIdx, hasMore);
    }

    @Override
    public List<AuditLog> findQrExportHistory(Long batchId) {
        Batch batch = batchRepository.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }

        List<Long> packageIds = packageRepository.findByBatchIdOrderByIdAsc(batchId).stream()
                .map(PackageEntity::getId)
                .toList();
        if (packageIds.isEmpty()) {
            return List.of();
        }

        return auditLogRepository.findByEntityAndEntityIdInOrderByIdDesc("packages", packageIds, 100)
                .stream()
                .filter(log -> log.getAction() != null && log.getAction().startsWith("QR_"))
                .toList();
    }

    @Override
    @Transactional
    public ExtraQrResult generateExtraQrCodes(Long batchId, int extraCount, String reason, Long actorId) {
        if (reason == null || reason.isBlank()) {
            throw new ConflictException(ErrorCode.EXTRA_QR_REASON_REQUIRED,
                    List.of("reason is required when generating extra QR codes"));
        }

        Batch batch = batchRepository.findById(batchId);
        if (batch == null) {
            throw new EntityNotFoundException(ErrorCode.BATCH_NOT_FOUND);
        }

        if (batch.getStatus() != BatchStatus.ACTIVE) {
            throw new ConflictException(ErrorCode.BATCH_NOT_ACTIVE,
                    List.of("Batch status is '" + batch.getStatus() + "', required 'ACTIVE'"));
        }

        PackageEntity pkg = packageRepository.findLatestByBatchId(batchId);
        if (pkg == null) {
            throw new EntityNotFoundException(ErrorCode.PACKAGE_NOT_FOUND);
        }

        long now = System.currentTimeMillis();
        int previousUnitCount = pkg.getUnitCount() != null ? pkg.getUnitCount() : 0;
        int existingCount = qrCodeRepository.countByPackageId(pkg.getId());
        requireSignableSnapshot(batchId);
        if (existingCount == 0 && previousUnitCount > 0) {
            generateQrBatch(pkg, previousUnitCount, QrCodeStatus.GENERATED, now);
            existingCount = previousUnitCount;
        }

        List<QrCode> extraCodes = generateQrBatch(pkg, extraCount, QrCodeStatus.GENERATED, now);

        int newTotalUnitCount = Math.max(previousUnitCount, existingCount) + extraCount;
        pkg.setUnitCount(newTotalUnitCount);
        packageRepository.merge(pkg);

        Map<String, Object> auditDetail = new LinkedHashMap<>();
        auditDetail.put("batchId", batchId);
        auditDetail.put("previousUnitCount", previousUnitCount);
        auditDetail.put("addedCount", extraCount);
        auditDetail.put("totalUnitCount", newTotalUnitCount);
        auditDetail.put("reason", reason.trim());

        return new ExtraQrResult(batch, pkg, previousUnitCount, extraCount, newTotalUnitCount, reason.trim(), extraCodes, auditDetail);
    }

    private boolean isQrViewableStatus(BatchStatus status) {
        return status == BatchStatus.ACTIVE
                || status == BatchStatus.ANCHORING
                || status == BatchStatus.SHIPPED
                || status == BatchStatus.RECALLED;
    }

    private List<String> validateActivationPreconditions(Batch batch, List<CultivationEvent> events) {
        List<String> missing = new ArrayList<>();

        BatchStatus batchStatus = batch.getStatus();
        if (batchStatus != BatchStatus.HARVESTED && batchStatus != BatchStatus.ANCHOR_FAILED) {
            missing.add("Batch status must be HARVESTED or ANCHOR_FAILED (current: " + batchStatus + ")");
        }

        boolean hasHarvestEvent = events.stream().anyMatch(e ->
                e.getEventType() == EventType.HARVEST
                        && e.getReviewStatus() != EventReviewStatus.REJECTED);
        if (batch.getActualHarvestDate() == null && !hasHarvestEvent) {
            missing.add("Batch has no harvest record (missing actual_harvest_date or harvest event)");
        }

        if (events.isEmpty()) {
            missing.add("Batch has no cultivation events");
        } else {
            for (CultivationEvent event : events) {
                if (event.getStatus() == EventChainStatus.SUPERSEDED) {
                    continue;
                }
                boolean reviewOk = event.getReviewStatus() == EventReviewStatus.APPROVED;
                boolean chainOk = event.getStatus() == EventChainStatus.CONFIRMED;
                if (!reviewOk || !chainOk) {
                    missing.add("Event seq=" + event.getSeq() + " (" + event.getEventType()
                            + ") has review_status '" + event.getReviewStatus()
                            + "' and status '" + event.getStatus()
                            + "', must be APPROVED & CONFIRMED or SUPERSEDED");
                }
            }
        }

        return missing;
    }

    private boolean ensureScannableCode(QrCode qr) {
        if (qr.getQrCode() != null && APP_QR_CODE.matcher(qr.getQrCode()).matches()) {
            return false;
        }
        String code;
        do {
            code = qrLabelExportService.generateRandomCode();
        } while (qrCodeRepository.existsByCode(code));
        qr.setQrCode(code);
        return true;
    }

    private List<QrCode> generateQrBatch(PackageEntity pkg, int count, QrCodeStatus status, long now) {
        List<QrCode> created = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String code;
            do {
                code = qrLabelExportService.generateRandomCode();
            } while (qrCodeRepository.existsByCode(code));

            QrCode qr = QrCode.builder()
                    .pkg(pkg)
                    .qrCode(code)
                    .status(status)
                    .generatedAt(now)
                    .activatedAt(status == QrCodeStatus.PRINTED ? now : null)
                    .build();
            qrCodeRepository.persist(qr);
            created.add(qr);
        }
        return created;
    }

    private MerkleSnapshot requireSignableSnapshot(Long batchId) {
        MerkleSnapshot snapshot = snapshotRepository.findByBatchId(batchId);
        if (snapshot == null || snapshot.getRootHash() == null || snapshot.getRootHash().isBlank()) {
            throw new ConflictException(ErrorCode.QR_SIGNING_NOT_READY,
                    List.of("Batch " + batchId + " has no Merkle snapshot/root. Activate the batch before printing QR labels."));
        }
        return snapshot;
    }

    public static void requireNoExtraQrCodes(int existingCount, int unitCount) {
        if (existingCount > unitCount) {
            throw new ConflictException(ErrorCode.QR_COUNT_MISMATCH, List.of(
                    "Package có " + existingCount + " tem nhưng unitCount là " + unitCount));
        }
    }

    private List<QrCode> sliceByRange(List<QrCode> list, Integer fromSerial, Integer toSerial) {
        if (list.isEmpty()) {
            return List.of();
        }
        int start = fromSerial != null ? fromSerial - 1 : 0;
        int end = toSerial != null ? Math.min(toSerial, list.size()) : list.size();
        if (start >= list.size() || start >= end) {
            return List.of();
        }
        return new ArrayList<>(list.subList(start, end));
    }

    private String normalizeFormat(String format) {
        if (format == null || format.isBlank()) return "pdf";
        String f = format.trim().toLowerCase();
        return switch (f) {
            case "zpl", "csv" -> f;
            default -> "pdf";
        };
    }

    private boolean hasExistingPublicAnchor(Long batchId) {
        if (snapshotRepository == null || anchorRepository == null) {
            return false;
        }
        try {
            MerkleSnapshot previous = snapshotRepository.findByBatchId(batchId);
            if (previous == null || previous.getId() == null) {
                return false;
            }
            return anchorRepository.findBySnapshotId(previous.getId()).stream()
                    .anyMatch(a -> BlockchainChainUtil.isPublicChainName(a.getChainName(), blockchainConfig)
                            && (a.getStatus() == AnchorStatus.SUBMITTED || a.getStatus() == AnchorStatus.CONFIRMED));
        } catch (Exception e) {
            return false;
        }
    }

    private String resolveLastEventHash(List<CultivationEvent> events) {
        if (events == null || events.isEmpty()) {
            return MerkleHashUtil.ZERO_HASH;
        }
        for (int i = events.size() - 1; i >= 0; i--) {
            String hashed = jakarta.ecofarm_backend.common.util.CanonicalJsonUtil.hashJson(events.get(i).getEventData());
            if (hashed != null && !hashed.isBlank()) {
                return hashed;
            }
        }
        return MerkleHashUtil.ZERO_HASH;
    }

    private String buildFinalizePayload(Batch batch, String batchIdHash, MerkleSnapshot snapshot, PackageEntity pkg,
                                        String rootHash, String prevHash, int fromSeq, int toSeq, int eventCount, boolean update) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", "FINALIZE_BATCH");
        payload.put("batchId", batchIdHash);
        payload.put("batchNumericId", batch.getId());
        payload.put("batchCode", batch.getBatchCode());
        payload.put("snapshotId", snapshot.getId());
        payload.put("root", rootHash);
        payload.put("rootHash", rootHash);
        payload.put("merkleRoot", rootHash);
        payload.put("eventHash", rootHash);
        payload.put("prevHash", prevHash != null ? prevHash : MerkleHashUtil.ZERO_HASH);
        payload.put("fromSeq", fromSeq);
        payload.put("toSeq", toSeq);
        payload.put("count", eventCount);
        payload.put("eventCount", eventCount);
        payload.put("packageId", pkg.getId());
        payload.put("unitCount", pkg.getUnitCount());
        payload.put("update", update);
        return toJson(payload);
    }

    private String toJson(Object obj) {
        try {
            return MAPPER.writeValueAsString(obj);
        } catch (Exception e) {
            return String.valueOf(obj);
        }
    }

    private List<QrCode> ensureAllQrCodes(PackageEntity pkg, int unitCount, long now) {
        List<QrCode> existing = qrCodeRepository.findByPackageIdOrderByIdAsc(pkg.getId());
        int missing = unitCount - existing.size();
        if (missing > 0) {
            generateQrBatch(pkg, missing, QrCodeStatus.GENERATED, now);
            return qrCodeRepository.findByPackageIdOrderByIdAsc(pkg.getId());
        }
        return existing;
    }
}
