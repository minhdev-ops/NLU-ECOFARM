package jakarta.ecofarm_backend.modules.packaging.facade.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ecofarm_backend.common.dto.ActorContext;
import jakarta.ecofarm_backend.common.enums.BatchStatus;
import jakarta.ecofarm_backend.common.enums.QrCodeStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.MerkleSnapshot;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.PackageEntity;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;
import jakarta.ecofarm_backend.infrastructure.service.ActivationResult;
import jakarta.ecofarm_backend.infrastructure.service.AuditLogService;
import jakarta.ecofarm_backend.infrastructure.service.ExtraQrResult;
import jakarta.ecofarm_backend.infrastructure.service.PackagingService;
import jakarta.ecofarm_backend.infrastructure.service.QrExportResult;
import jakarta.ecofarm_backend.infrastructure.service.QrLabelExportService;
import jakarta.ecofarm_backend.infrastructure.service.QrLabelView;
import jakarta.ecofarm_backend.modules.packaging.dto.ActivateBatchRequest;
import jakarta.ecofarm_backend.modules.packaging.dto.ActivateResponse;
import jakarta.ecofarm_backend.modules.packaging.dto.ExportQrLabelsRequest;
import jakarta.ecofarm_backend.modules.packaging.dto.ExtraQrRequest;
import jakarta.ecofarm_backend.support.TestDoubles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static jakarta.ecofarm_backend.support.TestDoubles.inject;
import static jakarta.ecofarm_backend.support.TestDoubles.proxy;
import static org.junit.jupiter.api.Assertions.*;

class PackagingFacadeImplTest {
    private final PackagingFacadeImpl facade = new PackagingFacadeImpl();

    @BeforeEach
    void setUp() {
        inject(facade, "auditLogService", proxy(AuditLogService.class, (p, m, a) -> null));
    }

    @Test
    void activateBatchMapsResultToResponse() {
        Batch batch = Batch.builder().id(1L).status(BatchStatus.ACTIVE).batchCode("DL-1").build();
        PackageEntity pkg = new PackageEntity();
        TestDoubles.inject(pkg, "id", 10L);
        pkg.setPackageCode("PKG-DL-1-123");
        pkg.setWeightKg(new BigDecimal("150.500"));
        pkg.setUnitCount(100);
        pkg.setPackedAt(1000L);

        MerkleSnapshot snapshot = MerkleSnapshot.builder().id(20L).rootHash("0xROOT").eventCount(5).build();
        snapshot.setBatch(batch);

        ActivationResult result = new ActivationResult(batch, pkg, snapshot, "0xROOT", 5, 30L, Map.of());

        inject(facade, "packagingService", proxy(PackagingService.class, (p, m, a) -> {
            if ("activateBatch".equals(m.getName())) return result;
            return null;
        }));

        ActivateResponse response = facade.activateBatch(
                1L,
                new ActivateBatchRequest(100, new BigDecimal("150.500"), null, null),
                new ActorContext(1L, null, null)).getData();

        assertEquals(1L, response.getBatchId());
        assertEquals("ACTIVE", response.getStatus());
        assertEquals(10L, response.getPackageInfo().getId());
        assertEquals("PKG-DL-1-123", response.getPackageInfo().getPackageCode());
        assertEquals(100, response.getPackageInfo().getUnitCount());
        assertEquals(new BigDecimal("150.500"), response.getPackageInfo().getWeightKg());
        assertEquals(20L, response.getSnapshotId());
        assertEquals("0xROOT", response.getRootHash());
        assertEquals(5, response.getEventCount());
    }

    @Test
    void exportQrLabelsDelegatesToServiceAndExports() {
        QrCode previewCode = QrCode.builder()
                .status(QrCodeStatus.GENERATED)
                .qrCode("ABCDEFGHIJKLMNOPQRSTUVWX")
                .generatedAt(1000L)
                .build();

        Batch batch = Batch.builder().id(1L).status(BatchStatus.ACTIVE).batchCode("DL-1").build();
        PackageEntity pkg = new PackageEntity();
        TestDoubles.inject(pkg, "id", 8L);
        pkg.setUnitCount(1);

        QrExportResult result = new QrExportResult(batch, pkg, List.of(previewCode), "pdf", false, "QR_GENERATED", Map.of());

        inject(facade, "packagingService", proxy(PackagingService.class, (p, m, a) -> {
            if ("prepareQrExport".equals(m.getName())) return result;
            return null;
        }));
        inject(facade, "qrLabelExportService", proxy(QrLabelExportService.class, (p, m, a) ->
                "exportPdf".equals(m.getName()) ? new byte[]{1, 2, 3} : null));

        byte[] resultBytes = facade.exportQrLabels(1L, ExportQrLabelsRequest.builder().reprint(false).build(), new ActorContext(null, null, null));

        assertNotNull(resultBytes);
        assertEquals(3, resultBytes.length);
    }

    @Test
    void previewQrLabelMapsViewToResponse() {
        QrLabelView view = new QrLabelView(1L, "DL-1", 10L, 42, "CODE123", QrCodeStatus.PRINTED, 900L, 1000L, "https://trace.com/t/CODE123");

        inject(facade, "packagingService", proxy(PackagingService.class, (p, m, a) -> {
            if ("previewQrLabel".equals(m.getName())) return view;
            return null;
        }));

        var response = facade.previewQrLabel(1L, 42).getData();

        assertEquals(1L, response.getBatchId());
        assertEquals("DL-1", response.getBatchCode());
        assertEquals(10L, response.getPackageId());
        assertEquals(42, response.getSerial());
        assertEquals("CODE123", response.getQrCode());
        assertEquals(QrCodeStatus.PRINTED, response.getStatus());
        assertEquals(900L, response.getGeneratedAt());
        assertEquals(1000L, response.getActivatedAt());
        assertEquals("https://trace.com/t/CODE123", response.getTraceUrl());
    }

    @Test
    void listQrLabelsMapsViewsToResponses() {
        QrLabelView view1 = new QrLabelView(1L, "DL-1", 10L, 1, "CODE1", QrCodeStatus.GENERATED, 900L, null, "https://trace.com/t/CODE1");
        QrLabelView view2 = new QrLabelView(1L, "DL-1", 10L, 2, "CODE2", QrCodeStatus.GENERATED, 900L, null, "https://trace.com/t/CODE2");

        inject(facade, "packagingService", proxy(PackagingService.class, (p, m, a) -> {
            if ("listQrLabels".equals(m.getName())) return List.of(view1, view2);
            return null;
        }));

        var responses = facade.listQrLabels(1L).getData();

        assertEquals(2, responses.size());
        assertEquals("CODE1", responses.get(0).getQrCode());
        assertEquals("CODE2", responses.get(1).getQrCode());
    }

    @Test
    void activateBatchRequestAcceptsPublishPublic() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        ActivateBatchRequest req = mapper.readValue("{\"unitCount\":120,\"publishPublic\":true}", ActivateBatchRequest.class);
        assertEquals(120, req.getUnitCount());
        assertEquals(Boolean.TRUE, req.getPublishPublic());
    }

    @Test
    void generateExtraQrCodesPopulatesSerialRange() {
        Batch batch = Batch.builder().id(1L).status(BatchStatus.ACTIVE).batchCode("DL-1").build();
        PackageEntity pkg = new PackageEntity();
        TestDoubles.inject(pkg, "id", 10L);
        List<QrCode> extra = List.of(
                QrCode.builder().qrCode("CODE11").status(QrCodeStatus.GENERATED).build(),
                QrCode.builder().qrCode("CODE12").status(QrCodeStatus.GENERATED).build()
        );
        ExtraQrResult result = new ExtraQrResult(batch, pkg, 10, 2, 12, "Bổ sung tem", extra, Map.of());

        inject(facade, "packagingService", proxy(PackagingService.class, (p, m, a) -> {
            if ("generateExtraQrCodes".equals(m.getName())) return result;
            return null;
        }));

        ExtraQrRequest req = new ExtraQrRequest(2, "Bổ sung tem");
        var resp = facade.generateExtraQrCodes(1L, req, new ActorContext(1L, null, null)).getData();
        assertEquals(11, resp.getFromSerial());
        assertEquals(12, resp.getToSerial());
        assertEquals(12, resp.getTotalUnitCount());
    }
}
