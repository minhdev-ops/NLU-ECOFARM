package jakarta.ecofarm_backend.modules.packaging.dto;

import jakarta.ecofarm_backend.common.enums.QrCodeStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QrLabelResponse {
    private Long batchId;
    private String batchCode;
    private Long packageId;
    private Integer serial;
    private String qrCode;
    private QrCodeStatus status;
    private Long generatedAt;
    private Long activatedAt;
    private String traceUrl;
}
