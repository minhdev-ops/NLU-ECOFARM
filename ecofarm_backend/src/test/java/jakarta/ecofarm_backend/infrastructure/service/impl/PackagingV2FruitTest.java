package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.EventChainStatus;
import jakarta.ecofarm_backend.common.enums.EventReviewStatus;
import jakarta.ecofarm_backend.common.enums.EventType;
import jakarta.ecofarm_backend.common.enums.QrCodeStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.CultivationEvent;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Fruit;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.PackageEntity;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.AnchorRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.BatchRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.CultivationEventRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.FruitRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.MerkleSnapshotRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.PackageRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.QrCodeRepository;
import jakarta.ecofarm_backend.infrastructure.persistence.repository.UserRepository;
import jakarta.ecofarm_backend.infrastructure.service.ActivationResult;
import jakarta.ecofarm_backend.infrastructure.service.MerkleTreeService;
import jakarta.ecofarm_backend.infrastructure.service.OutboxEventService;
import jakarta.ecofarm_backend.infrastructure.service.QrLabelExportService;
import jakarta.ecofarm_backend.infrastructure.service.QrLabelView;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class PackagingV2FruitTest {

    @Test
    void fruitServiceGeneratesExactUnitCountWithSequentialSerialNo() {
        List<Fruit> persisted = new ArrayList<>();
        FruitServiceImpl fruitService = new FruitServiceImpl();
        inject(fruitService, "fruitRepository", proxy(FruitRepository.class, (p, m, a) -> {
            if ("persistAll".equals(m.getName())) {
                @SuppressWarnings("unchecked")
                List<Fruit> items = (List<Fruit>) a[0];
                persisted.addAll(items);
            }
            return null;
        }));

        QrCode sharedQr = QrCode.builder().id(99L).qrCode("SHAREDCODE12345678901234").status(QrCodeStatus.GENERATED).build();
        List<Fruit> created = fruitService.generateForQrCode(sharedQr, 5);

        assertEquals(5, created.size());
        assertEquals(5, persisted.size());
        for (int i = 0; i < 5; i++) {
            assertEquals(i + 1, created.get(i).getSerialNo());
            assertSame(sharedQr, created.get(i).getQrCode());
        }
    }

    @Test
    void activateBatchV2CreatesOneSharedQrCodeAndExactUnitCountFruits() {
        PackagingServiceImpl service = new PackagingServiceImpl();
        Batch batch = Batch.builder()
                .id(1L)
                .batchCode("DL-2026-01")
                .status(BatchStatus.HARVESTED)
                .actualHarvestDate(System.currentTimeMillis())
                .version(0L)
                .build();

        CultivationEvent harvestEvent = CultivationEvent.builder()
                .seq(1)
                .eventType(EventType.HARVEST)
                .reviewStatus(EventReviewStatus.APPROVED)
                .status(EventChainStatus.CONFIRMED)
                .build();

        List<QrCode> persistedQrs = new ArrayList<>();
        List<Fruit> persistedFruits = new ArrayList<>();
        AtomicLong idGen = new AtomicLong(100);

        inject(service, "batchRepository", proxy(BatchRepository.class, (p, m, a) -> {
            if ("findById".equals(m.getName())) return batch;
            if ("save".equals(m.getName())) return batch;
            return null;
        }));
        inject(service, "cultivationEventRepository", proxy(CultivationEventRepository.class, (p, m, a) ->
                "findByBatchIdOrderBySeqAsc".equals(m.getName()) ? List.of(harvestEvent) : null));
        inject(service, "packageRepository", new PackageRepository() {
            @Override
            public void persist(PackageEntity pkg) {
                inject(pkg, "id", idGen.incrementAndGet());
            }
        });
        inject(service, "userRepository", proxy(UserRepository.class, (p, m, a) -> Optional.empty()));
        inject(service, "merkleTreeService", proxy(MerkleTreeService.class, (p, m, a) ->
                new MerkleTreeService.MerkleResult("0xROOTHASH", List.of("0xLEAF1"), "{}")));
        inject(service, "snapshotRepository", proxy(MerkleSnapshotRepository.class, (p, m, a) -> null));
        inject(service, "anchorRepository", proxy(AnchorRepository.class, (p, m, a) -> null));
        inject(service, "outboxEventService", proxy(OutboxEventService.class, (p, m, a) -> {
            if ("findNextSeqByBatchIdHash".equals(m.getName())) return 1;
            return null;
        }));
        inject(service, "qrCodeRepository", new QrCodeRepository() {
            @Override
            public boolean existsByCode(String code) {
                return false;
            }

            @Override
            public void persist(QrCode qrCode) {
                inject(qrCode, "id", idGen.incrementAndGet());
                persistedQrs.add(qrCode);
            }
        });
        inject(service, "qrLabelExportService", proxy(QrLabelExportService.class, (p, m, a) ->
                "generateRandomCode".equals(m.getName()) ? "ABCDEFGHIJKLMNOPQRSTUVWX" : null));

        FruitServiceImpl fruitService = new FruitServiceImpl();
        inject(fruitService, "fruitRepository", proxy(FruitRepository.class, (p, m, a) -> {
            if ("persistAll".equals(m.getName())) {
                @SuppressWarnings("unchecked")
                List<Fruit> items = (List<Fruit>) a[0];
                persistedFruits.addAll(items);
            }
            return null;
        }));
        inject(service, "fruitService", fruitService);

        ActivationResult result = service.activateBatchV2(1L, 12, new BigDecimal("24.500"), "batch v2", 0L, 7L, false);

        assertEquals(12, result.pkg().getUnitCount());
        assertEquals(1, persistedQrs.size());
        assertEquals("ABCDEFGHIJKLMNOPQRSTUVWX", persistedQrs.get(0).getQrCode());
        assertEquals(QrCodeStatus.GENERATED, persistedQrs.get(0).getStatus());
        assertEquals(12, persistedFruits.size());
        for (int i = 0; i < 12; i++) {
            assertEquals(i + 1, persistedFruits.get(i).getSerialNo());
            assertSame(persistedQrs.get(0), persistedFruits.get(i).getQrCode());
        }
        assertEquals(12, result.auditDetail().get("fruitCount"));
        assertEquals("ABCDEFGHIJKLMNOPQRSTUVWX", result.auditDetail().get("qrCode"));
    }

    @Test
    void listQrLabelsV2ReturnsOneLabelPerFruitSharingCommonQrCode() {
        PackagingServiceImpl service = new PackagingServiceImpl();
        Batch batch = Batch.builder().id(1L).batchCode("DL-2026-01").status(BatchStatus.ACTIVE).build();
        PackageEntity pkg = PackageEntity.builder().id(10L).batch(batch).unitCount(3).build();
        QrCode sharedQr = QrCode.builder()
                .id(50L)
                .pkg(pkg)
                .qrCode("ABCDEFGHIJKLMNOPQRSTUVWX")
                .status(QrCodeStatus.GENERATED)
                .generatedAt(1000L)
                .build();

        List<Fruit> fruits = List.of(
                Fruit.builder().id(1L).qrCode(sharedQr).serialNo(1).build(),
                Fruit.builder().id(2L).qrCode(sharedQr).serialNo(2).build(),
                Fruit.builder().id(3L).qrCode(sharedQr).serialNo(3).build()
        );

        inject(service, "batchRepository", proxy(BatchRepository.class, (p, m, a) ->
                "findById".equals(m.getName()) ? batch : null));
        inject(service, "packageRepository", new PackageRepository() {
            @Override
            public PackageEntity findLatestByBatchId(Long batchId) {
                return pkg;
            }
        });
        inject(service, "qrCodeRepository", new QrCodeRepository() {
            @Override
            public List<QrCode> findByPackageIdOrderByIdAsc(Long packageId) {
                return List.of(sharedQr);
            }
        });
        FruitServiceImpl fruitService = new FruitServiceImpl();
        inject(fruitService, "fruitRepository", proxy(FruitRepository.class, (p, m, a) ->
                "findByQrCodeIdOrderBySerialNoAsc".equals(m.getName()) ? fruits : null));
        inject(service, "fruitService", fruitService);
        inject(service, "qrLabelExportService", new QrLabelExportServiceImpl());
        inject(service, "frontendBaseUrl", "https://ecofarm.vn");

        List<QrLabelView> labels = service.listQrLabelsV2(1L);

        assertEquals(3, labels.size());
        for (int i = 0; i < 3; i++) {
            assertEquals(i + 1, labels.get(i).serial());
            assertEquals("ABCDEFGHIJKLMNOPQRSTUVWX", labels.get(i).qrCode());
            assertEquals("https://ecofarm.vn/t/ABCDEFGHIJKLMNOPQRSTUVWX", labels.get(i).traceUrl());
        }
    }
}
