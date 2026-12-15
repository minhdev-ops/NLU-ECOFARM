package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.QrCodeStatus;
import jakarta.ecofarm_backend.common.exception.ConflictException;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Anchor;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.OutboxEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.PackageEntity;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.AnchorRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.BatchRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.CultivationEventRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.MerkleSnapshotRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.PackageRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.QrCodeRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.UserRepository;
import jakarta.ecofarm_backend.infrastructure.service.ActivationResult;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.QrExportResult;
import jakarta.ecofarm_backend.infrastructure.service.QrLabelExportService;
import jakarta.ecofarm_backend.infrastructure.service.QrLabelView;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.invokePrivate;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class PackagingServiceImplTest {
    private final PackagingServiceImpl service = new PackagingServiceImpl();

    private static CultivationEvent event(EventType type, EventReviewStatus review, EventChainStatus chain) {
        return CultivationEvent.builder().seq(1).eventType(type).reviewStatus(review).status(chain).build();
    }

    @Test
    void normalizeFormatDefaultsToPdf() {
        assertEquals("pdf", invokePrivate(service, "normalizeFormat", (String) null));
        assertEquals("pdf", invokePrivate(service, "normalizeFormat", "  "));
        assertEquals("pdf", invokePrivate(service, "normalizeFormat", "XLS"));
        assertEquals("zpl", invokePrivate(service, "normalizeFormat", " ZPL "));
        assertEquals("csv", invokePrivate(service, "normalizeFormat", "CSV"));
    }

    @Test
    void serialRangeSliceIsInclusive() {
        List<QrCode> codes = List.of(
                QrCode.builder().qrCode("CODE1").build(),
                QrCode.builder().qrCode("CODE2").build(),
                QrCode.builder().qrCode("CODE3").build());
        List<?> all = invokePrivate(service, "sliceByRange", codes, null, null);
        List<?> from2to3 = invokePrivate(service, "sliceByRange", codes, 2, 3);
        List<?> only2 = invokePrivate(service, "sliceByRange", codes, 2, 2);
        List<?> from4 = invokePrivate(service, "sliceByRange", codes, 4, null);
        assertEquals(3, all.size());
        assertEquals(2, from2to3.size());
        assertEquals(1, only2.size());
        assertEquals(0, from4.size());
    }

    @Test
    void activationPreconditionsAcceptHarvestedBatchWithConfirmedEvents() {
        Batch batch = Batch.builder().status(BatchStatus.HARVESTED).actualHarvestDate(System.currentTimeMillis()).build();
        List<CultivationEvent> events = List.of(
                event(EventType.HARVEST, EventReviewStatus.APPROVED, EventChainStatus.CONFIRMED));
        List<?> missing = invokePrivate(service, "validateActivationPreconditions", batch, events);
        assertTrue(missing.isEmpty());
    }

    @Test
    void activationPreconditionsListAllMissingItems() {
        Batch batch = Batch.builder().status(BatchStatus.DRAFT).build();
        List<String> missing = invokePrivate(service, "validateActivationPreconditions", batch, List.of());
        assertEquals(3, missing.size());
        assertTrue(missing.get(0).contains("HARVESTED"));
        assertTrue(missing.get(1).contains("no harvest record"));
        assertTrue(missing.get(2).contains("no cultivation events"));
    }

    @Test
    void unreviewedEventBlocksActivation() {
        Batch batch = Batch.builder().status(BatchStatus.HARVESTED).actualHarvestDate(System.currentTimeMillis()).build();
        List<String> missing = invokePrivate(service, "validateActivationPreconditions", batch,
                List.of(event(EventType.SOWING, EventReviewStatus.UNREVIEWED, EventChainStatus.PENDING)));
        assertEquals(1, missing.size());
        assertTrue(missing.get(0).contains("must be APPROVED"));
    }

    @Test
    void supersededUnreviewedEventWithApprovedReplacementPassesActivationPreconditions() {
        Batch batch = Batch.builder().status(BatchStatus.HARVESTED).actualHarvestDate(System.currentTimeMillis()).build();
        List<String> missing = invokePrivate(service, "validateActivationPreconditions", batch, List.of(
                event(EventType.IRRIGATE, EventReviewStatus.UNREVIEWED, EventChainStatus.SUPERSEDED),
                event(EventType.IRRIGATE, EventReviewStatus.APPROVED, EventChainStatus.CONFIRMED)
        ));
        assertTrue(missing.isEmpty());
    }

    @Test
    void scannableCodeRewriteDecision() {
        inject(service, "qrLabelExportService", proxy(QrLabelExportService.class, (p, m, a) ->
                "generateRandomCode".equals(m.getName()) ? "ZZZZZZZZZZZZZZZZZZZZZZZZ" : null));
        inject(service, "qrCodeRepository", new QrCodeRepository() {
            @Override public boolean existsByCode(String code) { return false; }
        });

        boolean alreadyScannable = invokePrivate(service, "ensureScannableCode",
                QrCode.builder().qrCode("ABCDEFGHIJKLMNOPQRSTUVWX").build());
        boolean legacyRewritten = invokePrivate(service, "ensureScannableCode", QrCode.builder().qrCode("EF-0001").build());
        boolean nullRewritten = invokePrivate(service, "ensureScannableCode", QrCode.builder().qrCode(null).build());
        assertFalse(alreadyScannable);
        assertTrue(legacyRewritten);
        assertTrue(nullRewritten);
    }

    @Test
    void requireNoExtraQrCodes() {
        assertDoesNotThrow(() -> PackagingServiceImpl.requireNoExtraQrCodes(0, 5));
        assertDoesNotThrow(() -> PackagingServiceImpl.requireNoExtraQrCodes(1, 3));
        assertDoesNotThrow(() -> PackagingServiceImpl.requireNoExtraQrCodes(0, 0));
        assertDoesNotThrow(() -> PackagingServiceImpl.requireNoExtraQrCodes(5, 5));
        assertDoesNotThrow(() -> PackagingServiceImpl.requireNoExtraQrCodes(1, 1));

        ConflictException error = assertThrows(ConflictException.class,
                () -> PackagingServiceImpl.requireNoExtraQrCodes(6, 5));
        assertEquals(1, error.getErrors().size());
    }

    @Test
    void qrViewableStatusesIncludeActiveAnchoringShippedAndRecalled() {
        assertTrue((boolean) invokePrivate(service, "isQrViewableStatus", BatchStatus.ACTIVE));
        assertTrue((boolean) invokePrivate(service, "isQrViewableStatus", BatchStatus.ANCHORING));
        assertTrue((boolean) invokePrivate(service, "isQrViewableStatus", BatchStatus.SHIPPED));
        assertTrue((boolean) invokePrivate(service, "isQrViewableStatus", BatchStatus.RECALLED));
        assertFalse((boolean) invokePrivate(service, "isQrViewableStatus", BatchStatus.DRAFT));
        assertFalse((boolean) invokePrivate(service, "isQrViewableStatus", BatchStatus.HARVESTED));
    }

    @Test
    void batchActivationAndExportAlwaysGenerateOnlyOneQrPerAnchoredBatch() {
        Batch batch = Batch.builder().id(12L).batchCode("DL-GH1-121226").status(BatchStatus.ACTIVE).build();
        PackageEntity pkg = new PackageEntity();
        inject(pkg, "id", 33L);
        pkg.setBatch(batch);
        pkg.setUnitCount(500);
        MerkleSnapshot snapshot = MerkleSnapshot.builder().id(44L).batch(batch).rootHash("0x" + "ab".repeat(32)).build();
        List<QrCode> storedCodes = new ArrayList<>();
        AtomicInteger codeCounter = new AtomicInteger(1);

        inject(service, "batchRepository", proxy(BatchRepository.class, (p, m, a) ->
                "findById".equals(m.getName()) ? batch : null));
        inject(service, "packageRepository", new PackageRepository() {
            @Override
            public PackageEntity findLatestByBatchId(Long batchId) {
                return pkg;
            }
        });
        inject(service, "snapshotRepository", proxy(MerkleSnapshotRepository.class, (p, m, a) ->
                "findByBatchId".equals(m.getName()) ? snapshot : null));
        inject(service, "qrCodeRepository", new QrCodeRepository() {
            @Override public List<QrCode> findByPackageIdOrderByIdAsc(Long packageId) { return new ArrayList<>(storedCodes); }
            @Override public boolean existsByCode(String code) { return false; }
            @Override public void persist(QrCode qr) {
                inject(qr, "id", 900L + storedCodes.size());
                storedCodes.add(qr);
            }
            @Override public QrCode merge(QrCode qr) { return qr; }
        });
        inject(service, "qrLabelExportService", new QrLabelExportServiceImpl() {
            @Override
            public String generateRandomCode() {
                return "BATCHCODE00000000000000" + codeCounter.getAndIncrement();
            }
        });
        inject(service, "frontendBaseUrl", "https://trace.ecofarm.local");

        QrExportResult export = service.prepareQrExport(12L, false, null, null, "pdf");
        assertEquals(1, storedCodes.size(), "Even when unitCount=500, only 1 batch QR should be created");
        assertEquals(1, export.codesToPrint().size());
        assertEquals(QrCodeStatus.PRINTED, export.codesToPrint().get(0).getStatus());

        List<QrLabelView> listed = service.listQrLabels(12L);
        assertEquals(1, listed.size());
        assertEquals(storedCodes.get(0).getQrCode(), listed.get(0).qrCode());

        QrLabelView preview = service.previewQrLabel(12L, 99);
        assertEquals(1, preview.serial());
        assertEquals(storedCodes.get(0).getQrCode(), preview.qrCode());
    }

    @Test
    void activationPreconditionsAllowAnchorFailedBatch() {
        Batch batch = Batch.builder().status(BatchStatus.ANCHOR_FAILED).actualHarvestDate(System.currentTimeMillis()).build();
        List<CultivationEvent> events = List.of(
                event(EventType.HARVEST, EventReviewStatus.APPROVED, EventChainStatus.CONFIRMED));
        List<?> missing = invokePrivate(service, "validateActivationPreconditions", batch, events);
        assertTrue(missing.isEmpty());
    }

    @Test
    void activateBatchExcludesSupersededEventsFromMerkleTree() {
        Batch batch = Batch.builder().id(20L).batchCode("DL-GH1-141226").status(BatchStatus.HARVESTED)
                .actualHarvestDate(System.currentTimeMillis()).build();
        String zero = "0x" + "0".repeat(64);
        CultivationEvent sowing = CultivationEvent.builder().id(1L).seq(1).eventType(EventType.SOWING)
                .reviewStatus(EventReviewStatus.APPROVED).status(EventChainStatus.CONFIRMED)
                .eventData("{\"step\":1}").prevHash(zero).build();
        CultivationEvent qcOld = CultivationEvent.builder().id(2L).seq(2).eventType(EventType.QC)
                .reviewStatus(EventReviewStatus.APPROVED).status(EventChainStatus.SUPERSEDED)
                .eventData("{\"step\":2}").prevHash(zero).build();
        CultivationEvent harvest = CultivationEvent.builder().id(3L).seq(3).eventType(EventType.HARVEST)
                .reviewStatus(EventReviewStatus.APPROVED).status(EventChainStatus.CONFIRMED)
                .eventData("{\"step\":3}").prevHash(zero).build();
        List<CultivationEvent> allEvents = List.of(sowing, qcOld, harvest);

        List<OutboxEvent> outboxes = new ArrayList<>();
        inject(service, "batchRepository", proxy(BatchRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findById" -> batch;
            case "save" -> a[0];
            default -> null;
        }));
        inject(service, "cultivationEventRepository", proxy(CultivationEventRepository.class, (p, m, a) -> switch (m.getName()) {
            case "findByBatchIdOrderBySeqAsc" -> allEvents;
            case "save" -> a[0];
            default -> null;
        }));
        inject(service, "packageRepository", new PackageRepository() {
            @Override public void persist(PackageEntity p) { inject(p, "id", 71L); }
        });
        inject(service, "userRepository", proxy(UserRepository.class, (p, m, a) -> Optional.empty()));
        inject(service, "merkleBatchingService", new MerkleBatchingServiceImpl());
        inject(service, "snapshotRepository", proxy(MerkleSnapshotRepository.class, (p, m, a) -> {
            if ("persist".equals(m.getName())) { inject(a[0], "id", 81L); }
            return null;
        }));
        inject(service, "anchorRepository", proxy(AnchorRepository.class, (p, m, a) -> null));
        inject(service, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) -> switch (m.getName()) {
            case "findNextSeqByBatchIdHash" -> 4;
            case "persist" -> {
                OutboxEvent oe = (OutboxEvent) a[0];
                inject(oe, "id", 91L);
                outboxes.add(oe);
                yield null;
            }
            default -> null;
        }));
        inject(service, "blockchainConfig", new jakarta.ecofarm_backend.config.BlockchainConfig());

        ActivationResult result = service.activateBatch(20L, 10, BigDecimal.TEN, "ok", null, 1L, false);

        assertEquals(2, result.eventCount(), "SUPERSEDED QC event must be excluded from Merkle snapshot");
        assertNotNull(sowing.getMerkleProof());
        assertNull(qcOld.getMerkleProof());
        assertNotNull(harvest.getMerkleProof());

        String expectedRoot = new MerkleTreeServiceImpl()
                .buildTree(batch.getBatchCode(), List.of(sowing, harvest)).merkleRoot();
        assertEquals(expectedRoot, result.rootHash());
        assertEquals(1, outboxes.size());
        assertFalse(outboxes.get(0).getPayload().contains("\"prevHash\":\"" + zero + "\""));
    }
}
