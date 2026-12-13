package jakarta.ecofarm_backend.infrastructure.service.impl;

import jakarta.ecofarm_backend.common.enums.QrCodeStatus;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;
import jakarta.ecofarm_backend.infrastructure.service.QrLabelExportService;
import jakarta.ecofarm_backend.infrastructure.service.QrLabelView;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QrLabelPreviewTest {

    private static final String BASE = "https://trace.ecofarm.vn";
    private static final String CODE = "7fK2mQ9xLp4TzR8sVn1BcY6d";

    private final QrLabelExportService service = new QrLabelExportServiceImpl();

    @Test
    void labelPreviewMapsBatchAndQrCodeFields() {
        Batch batch = Batch.builder().id(7L).batchCode("DL-NM01-20261118").build();

        QrCode qr = QrCode.builder()
                .id(99L)
                .qrCode(CODE)
                .status(QrCodeStatus.PRINTED)
                .generatedAt(1793240000000L)
                .activatedAt(1793250000000L)
                .build();

        QrLabelView view = service.buildLabelPreview(batch, 5L, qr, 42, BASE);

        assertEquals(7L, view.batchId());
        assertEquals("DL-NM01-20261118", view.batchCode());
        assertEquals(5L, view.packageId());
        assertEquals(42, view.serial());
        assertEquals(CODE, view.qrCode());
        assertEquals(QrCodeStatus.PRINTED, view.status());
        assertEquals(1793240000000L, view.generatedAt());
        assertEquals(1793250000000L, view.activatedAt());
        assertEquals(BASE + "/t/" + CODE, view.traceUrl());
    }

    @Test
    void traceUrlStripsTrailingSlashesFromBaseUrl() {
        Batch batch = Batch.builder().id(7L).batchCode("DL-NM01-20261118").build();
        QrCode qr = QrCode.builder().id(100L).qrCode(CODE).status(QrCodeStatus.GENERATED).build();

        QrLabelView view = service.buildLabelPreview(batch, 5L, qr, 1, BASE + "///");

        assertEquals(BASE + "/t/" + CODE, view.traceUrl());
    }
}
