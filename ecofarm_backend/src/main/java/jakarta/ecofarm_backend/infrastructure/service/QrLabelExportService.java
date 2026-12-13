package jakarta.ecofarm_backend.infrastructure.service;

import jakarta.ecofarm_backend.infrastructure.persistence.entity.Batch;
import jakarta.ecofarm_backend.infrastructure.persistence.entity.QrCode;

import java.util.List;

public interface QrLabelExportService {

    String generateRandomCode();

    String buildTraceUrl(String frontendBaseUrl, String qrCode);

    String buildTraceUrl(String frontendBaseUrl, QrCode qr);

    QrLabelView buildLabelPreview(Batch batch, Long packageId, QrCode qr, Integer serial, String frontendBaseUrl);

    byte[] exportPdf(Batch batch, List<QrCode> codes, boolean reprint, String frontendBaseUrl);

    byte[] exportZpl(Batch batch, List<QrCode> codes, boolean reprint, String frontendBaseUrl);

    byte[] exportCsv(Batch batch, List<QrCode> codes, boolean reprint, String frontendBaseUrl);
}
